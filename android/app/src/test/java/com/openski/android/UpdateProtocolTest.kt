package com.openski.android

import org.junit.Assert.*
import org.junit.Test

class UpdateProtocolTest {
    private fun hex(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun framesMatchTheWireProtocol() {
        assertArrayEquals(hex(1, 0x10, 0x20, 0, 0, 0x2a, 1, 0, 0, 2, 0xaa, 0xbb), UpdateProtocol.begin(0x2010, 298, hex(0xaa, 0xbb)))
        assertArrayEquals(hex(2), UpdateProtocol.end())
        assertArrayEquals(hex(3), UpdateProtocol.abort())
        assertArrayEquals(hex(4), UpdateProtocol.confirm())
        val image = ByteArray(10) { it.toByte() }
        assertArrayEquals(hex(4, 0, 0, 0, 4, 5, 6, 7), UpdateProtocol.block(4, image, 4))
        assertArrayEquals(hex(8, 0, 0, 0, 8, 9), UpdateProtocol.block(8, image, 4))
    }

    @Test fun decodesAcksAndBootInfo() {
        assertEquals(UpdateAck(0x90, 5, 0x01020304), UpdateProtocol.decodeAck(hex(0x90, 5, 4, 3, 2, 1)))
        assertNull(UpdateProtocol.decodeAck(hex(0x90, 5, 4)))
        assertNull(UpdateProtocol.decodeAck(hex(1, 0, 0, 0, 0, 0)))
        val info = hex(1, 1, 8, 0, 0, 0, 0x2a, 1, 0, 0) + "xiao-boot\u0000abc 2026-12-30\u0000".toByteArray()
        assertEquals(BootInfo("xiao-boot", "abc 2026-12-30", 298, true, 8), UpdateProtocol.decodeInfo(info))
        assertNull(UpdateProtocol.decodeInfo(info.copyOf(12)))
        assertNull(UpdateProtocol.decodeInfo(hex(2) + info.copyOfRange(1, info.size)))
    }
}
