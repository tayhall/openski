package com.openski.android

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class UpdateAck(val opcode: Int, val result: Int, val received: Int)
data class BootInfo(val target: String, val build: String, val buildNumber: Long, val onTrial: Boolean, val received: Int)

/** Firmware update frames (docs/ble-protocol.md); all numbers little endian. */
object UpdateProtocol {
    const val ACK_BEGIN = 0x81
    const val ACK_END = 0x82
    const val ACK_CONFIRM = 0x84
    const val ACK_DATA = 0x90
    const val GAP = 5

    private fun buffer(size: Int) = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)

    fun begin(size: Int, buildNumber: Long, signature: ByteArray): ByteArray =
        buffer(10 + signature.size).put(1).putInt(size).putInt(buildNumber.toInt()).put(signature.size.toByte()).put(signature).array()
    fun end() = byteArrayOf(2)
    fun abort() = byteArrayOf(3)
    fun confirm() = byteArrayOf(4)
    fun block(offset: Int, image: ByteArray, max: Int): ByteArray {
        val length = minOf(max, image.size - offset)
        return buffer(4 + length).putInt(offset).put(image, offset, length).array()
    }

    fun decodeAck(bytes: ByteArray): UpdateAck? {
        if (bytes.size != 6 || bytes[0] >= 0) return null   // acknowledgement opcodes have the top bit set
        val received = ByteBuffer.wrap(bytes, 2, 4).order(ByteOrder.LITTLE_ENDIAN).int
        return UpdateAck(bytes[0].toInt() and 255, bytes[1].toInt() and 255, received)
    }

    fun decodeInfo(bytes: ByteArray): BootInfo? {
        if (bytes.size < 12 || bytes[0] != 1.toByte()) return null
        val numbers = ByteBuffer.wrap(bytes, 2, 8).order(ByteOrder.LITTLE_ENDIAN)
        val received = numbers.int
        val buildNumber = numbers.int.toLong() and 0xffff_ffffL
        val parts = String(bytes, 10, bytes.size - 10, Charsets.UTF_8).split('\u0000')
        if (parts.size < 3) return null   // both strings must be terminated
        return BootInfo(parts[0], parts[1], buildNumber, bytes[1] != 0.toByte(), received)
    }
}
