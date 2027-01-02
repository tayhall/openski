package com.openski.android

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Decodes what the boot's encoder produced (compact_records.txt, written by tools/test_compact_records.cpp). */
class CompactDownloadTest {
    private val lines = javaClass.getResource("/compact_records.txt")!!.readText().lines()
    private fun bytes(hex: String) = ByteArray(hex.length / 2) { hex.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
    private val records = bytes(lines.first { it.startsWith("r ") }.substring(2))
    private val bodies = lines.filter { it.startsWith("p ") }.map { bytes(it.substring(2)) }
    private fun chunk(index: Int, body: ByteArray) =
        byteArrayOf(0xd2.toByte(), index.toByte(), (index shr 8).toByte(), (index shr 16).toByte()) + body

    @Test fun everyRecordComesBackByteForByte() {
        val validator = TransferValidator(records.size / 16)
        val rebuilt = java.io.ByteArrayOutputStream()
        for (body in bodies) {
            val chunk = FlashChunk.decode(chunk(validator.next, body))!!
            assertEquals(true, chunk.withFlags)
            assertEquals(true, validator.accept(chunk))
            chunk.records.forEach { rebuilt.write(it.raw) }
        }
        assertArrayEquals(records, rebuilt.toByteArray())
    }

    @Test fun aCutOrEmptyPacketIsRefused() {
        assertNull(FlashChunk.decode(chunk(0, bodies.first().copyOf(bodies.first().size - 1))))
        assertNull(FlashChunk.decode(chunk(0, ByteArray(0))))
        assertNull(FlashChunk.decode(chunk(0, bodies.first().copyOf(15))))
        // A number that never ends must not run past the packet.
        assertNull(FlashChunk.decode(chunk(0, bodies.first().copyOf(16) + ByteArray(40) { 0xff.toByte() })))
    }

    @Test fun aFailedCompactDownloadFallsBackToThePlainOne() {
        assertEquals(RecorderCommand.DOWNLOAD_COMPACT, DownloadRule.opcode(0))
        assertEquals(RecorderCommand.DOWNLOAD, DownloadRule.opcode(1))
        assertEquals(RecorderCommand.DOWNLOAD, DownloadRule.opcode(3))
    }

    @Test fun threeFailuresSlowTheRetriesButNeverStopThem() {
        assertEquals(true, DownloadRule.mayStart(0, 0))
        assertEquals(true, DownloadRule.mayStart(2, 0))
        assertEquals(false, DownloadRule.mayStart(3, 59_999))
        assertEquals(true, DownloadRule.mayStart(3, 60_000))
        assertEquals(true, DownloadRule.mayStart(40, 60_000))
    }

    @Test fun theCompactDownloadHasItsOwnCommand() {
        assertArrayEquals(byteArrayOf(5, 1, 2, 0, 0), RecorderCommand.bytes(RecorderCommand.DOWNLOAD, 513))
        assertArrayEquals(byteArrayOf(11, 1, 2, 0, 0), RecorderCommand.bytes(RecorderCommand.DOWNLOAD_COMPACT, 513))
    }
}
