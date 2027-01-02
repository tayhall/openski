package com.openski.android

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class RecorderStatus(val opcode: Int, val result: Int, val flags: Int,
    val samples: Int, val dropped: Int, val capacity: Int, val version: Int = 2) {
    val storageReady get() = flags and 1 != 0
    val recording get() = flags and 2 != 0
    val hasSession get() = flags and 4 != 0
    val full get() = flags and 8 != 0
    val storageError get() = flags and 16 != 0
    val production get() = flags and 64 != 0
    companion object {
        fun decode(bytes: ByteArray): RecorderStatus? {
            if (bytes.size != 16) return null
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val version = b.get().toInt() and 255
            if (version != 2 && version != 3) return null
            val opcode = b.get().toInt() and 255
            val result = b.get().toInt() and 255
            val flags = b.get().toInt() and 255
            val samples = b.int
            val dropped = b.int
            val capacity = b.int
            if (samples < 0 || dropped < 0 || capacity < 0 || samples > capacity) return null
            return RecorderStatus(opcode, result, flags, samples, dropped, capacity, version)
        }
    }
}

data class FlashRecord(val timestampUs: Long, val sample: SensorSample, val raw: ByteArray) {
    companion object {
        /** [withFlags] is true only for version-3 records (marker 0xd1), whose low three timestamp bits are flags:
         *  bit 0 accelerometer near rail, bit 1 gyro near rail, bit 2 earlier samples dropped immediately before
         *  (mapped to quality 16). Legacy records must never be masked. */
        /** Flash-record flag bit 2 (low bits of the stored timestamp); bits 0 and 1 equal the live rail bits. */
        private const val FLASH_DROPPED_BEFORE = 4

        fun decode(raw: ByteArray, withFlags: Boolean = false): FlashRecord? {
            if (raw.size != 16) return null
            val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            val stored = b.int.toLong() and 0xffff_ffffL
            val flags = if (withFlags) (stored and 7L).toInt() else 0
            val us = if (withFlags) stored and 7L.inv() else stored
            val quality = (flags and SensorSample.QUALITY_RAIL_MASK) or
                (if (flags and FLASH_DROPPED_BEFORE != 0) SensorSample.QUALITY_DROPPED_BEFORE else 0)
            return FlashRecord(us, SensorSample(-1, us / 1000,
                b.short / 100f, b.short / 100f, b.short / 100f,
                b.short / 1000f, b.short / 1000f, b.short / 1000f, quality), raw.copyOf())
        }
    }
}

data class FlashChunk(val firstIndex: Int, val records: List<FlashRecord>, val withFlags: Boolean = false) {
    companion object {
        fun decode(bytes: ByteArray): FlashChunk? {
            if (bytes.size < 20) return null
            val marker = bytes[0].toInt() and 255
            if (marker != 0xd0 && marker != 0xd1 && marker != 0xd2) return null
            val withFlags = marker != 0xd0
            val index = (bytes[1].toInt() and 255) or ((bytes[2].toInt() and 255) shl 8) or
                ((bytes[3].toInt() and 255) shl 16)
            val raws = if (marker == 0xd2) expand(bytes) ?: return null else {
                if ((bytes.size - 4) % 16 != 0) return null
                (4 until bytes.size step 16).map { bytes.copyOfRange(it, it + 16) }
            }
            return FlashChunk(index, raws.map { FlashRecord.decode(it, withFlags) ?: return null }, withFlags)
        }

        /**
         * The records of a compact packet (marker 0xd2): the first whole, then each as its change from the one before
         * (lib/Transfer/src/CompactRecords.h). Null if the packet is cut short or malformed.
         */
        private fun expand(bytes: ByteArray): List<ByteArray>? {
            var at = 20
            fun varint(): Long? {
                var value = 0L
                for (shift in 0..35 step 7) {
                    if (at >= bytes.size) return null
                    val b = bytes[at++].toInt() and 255
                    value = value or ((b and 127).toLong() shl shift)
                    if (b < 128) return value
                }
                return null
            }
            fun unzigzag(v: Long) = (v ushr 1) xor -(v and 1L)
            val first = bytes.copyOfRange(4, 20)
            val records = mutableListOf(first)
            val start = ByteBuffer.wrap(first).order(ByteOrder.LITTLE_ENDIAN)
            var time = (start.int.toLong() and 0xffff_ffffL) and 7L.inv()
            val readings = IntArray(6) { start.short.toInt() }
            var step = 0L
            while (at < bytes.size) {
                val head = varint() ?: return null
                step += unzigzag(head ushr 3)
                time = (time + step * 8) and 0xffff_ffffL
                val record = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).putInt((time or (head and 7L)).toInt())
                for (i in 0 until 6) {
                    readings[i] += unzigzag(varint() ?: return null).toInt()
                    if (readings[i] < Short.MIN_VALUE || readings[i] > Short.MAX_VALUE) return null
                    record.putShort(readings[i].toShort())
                }
                records.add(record.array())
            }
            return records
        }
    }
}

/** A gap, duplicate, or overrun must never qualify a transfer for erasure. */
class TransferValidator(val expected: Int) {
    var next = 0
        private set
    /** Record layout of this transfer, known after the first accepted chunk (null before). */
    var withFlags: Boolean? = null
        private set
    /** Capture record format to commit with the data: 3 with quality flags, otherwise 2. */
    val recordFormat: Int get() = if (withFlags == true) 3 else 2
    fun accept(chunk: FlashChunk): Boolean {
        if (withFlags != null && withFlags != chunk.withFlags) return false
        if (chunk.firstIndex != next || chunk.records.isEmpty() || chunk.records.size > expected - next) return false
        withFlags = chunk.withFlags
        next += chunk.records.size
        return true
    }
    fun complete(status: RecorderStatus) = status.opcode == 0x85 && status.result == 0 &&
        !status.recording && !status.storageError && status.samples == expected && next == expected
}

/** Which download to ask a boot for. */
object DownloadRule {
    /** Three quick tries, then one a minute for as long as the boot is connected: a copy is never given up on. */
    fun mayStart(failedAttempts: Int, sinceLastFailureMs: Long) = failedAttempts < 3 || sinceLastFailureMs >= 60_000

    /** The compact one first; after any failed attempt the plain one, so a fault in it cannot keep data on the boot. */
    fun opcode(failedAttempts: Int) =
        if (failedAttempts == 0) RecorderCommand.DOWNLOAD_COMPACT else RecorderCommand.DOWNLOAD
}

object RecorderCommand {
    const val START = 1
    const val STOP = 2
    const val INFO = 3
    const val ERASE = 4
    const val DOWNLOAD = 5
    const val CANCEL = 6
    const val ZERO = 7
    const val SET_MODE = 8
    /** Time sync ping: `09 token_lo token_hi`. The answer is a [ClockPong]. */
    const val TIME_SYNC = 9
    /** DOWNLOAD answered with 0xd2 packets. A boot that does not know it answers result 6. */
    const val DOWNLOAD_COMPACT = 11
    fun timeSync(token: Int): ByteArray = byteArrayOf(TIME_SYNC.toByte(), token.toByte(), (token shr 8).toByte())
    /** For DOWNLOAD [offset] is the first record; for SET_MODE it is the mode (0 diagnostics, 1 production). */
    fun bytes(opcode: Int, offset: Int = 0): ByteArray = when (opcode) {
        DOWNLOAD, DOWNLOAD_COMPACT -> ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN).put(opcode.toByte()).putInt(offset).array()
        SET_MODE -> byteArrayOf(opcode.toByte(), offset.toByte())
        else -> byteArrayOf(opcode.toByte())
    }
}

/**
 * Reply to a time-sync ping (opcode 09, 16 bytes on the control characteristic): version 3, opcode 09, result,
 * flags, token echo (uint16 LE), sensor time in microseconds (uint64 LE, esp_timer since boot), two reserved bytes.
 * Result 6 means the firmware does not support time sync. [sensorUs] is only meaningful when [result] is 0.
 */
data class ClockPong(val result: Int, val flags: Int, val token: Int, val sensorUs: Long) {
    val ok get() = result == 0
    val unsupported get() = result == RESULT_UNSUPPORTED
    companion object {
        const val RESULT_UNSUPPORTED = 6
        /** Returns null for a frame that is not a version-3 opcode-09 reply, or (when [expectedToken] is given) has another token. */
        fun decode(bytes: ByteArray, expectedToken: Int? = null): ClockPong? {
            if (bytes.size != 16 || bytes[0].toInt() != 3 || bytes[1].toInt() != RecorderCommand.TIME_SYNC) return null
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            b.position(2)
            val result = b.get().toInt() and 255
            val flags = b.get().toInt() and 255
            val token = b.short.toInt() and 0xffff
            val sensorUs = b.long
            if (expectedToken != null && token != expectedToken) return null
            if (result == 0 && sensorUs < 0) return null   // beyond 2^63 microseconds is not a clock
            return ClockPong(result, flags, token, sensorUs)
        }
        /** True for any control reply that belongs to opcode 09, so it is not mistaken for a recorder status. */
        fun isTimeSyncReply(bytes: ByteArray) = bytes.size >= 2 && bytes[1].toInt() == RecorderCommand.TIME_SYNC
    }
}
