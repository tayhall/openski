package com.openski.android

interface UpdateTransport {
    fun control(bytes: ByteArray)
    fun data(bytes: ByteArray)
}

enum class SendState { IDLE, SENDING, REBOOTING, CONFIRMING, DONE, FAILED }

/** One firmware transfer to one boot: a window of blocks, then wait for the boot's acknowledgement. Driven
 *  entirely by events, so it can be tested without Bluetooth. */
class FirmwareSender(
    private val image: ByteArray,
    private val signature: ByteArray,
    private val buildNumber: Long,
    private val blockSize: Int,
    private val transport: UpdateTransport,
) {
    var state = SendState.IDLE
        private set
    var error: String? = null
        private set
    var progress = 0
        private set
    private var acked = 0
    private var rewinds = 0
    private var idles = 0
    private var endSent = false
    private var dropped = false      // the link went after `end`, so the next report is from after the restart
    private var noSensor = false

    fun start() {
        state = SendState.SENDING
        transport.control(UpdateProtocol.begin(image.size, buildNumber, signature))
    }

    fun onAck(ack: UpdateAck) {
        idles = 0
        when {
            state == SendState.SENDING && ack.opcode == UpdateProtocol.ACK_BEGIN ->
                if (ack.result == 0) window() else fail(reason(ack.result))
            state == SendState.SENDING && ack.opcode == UpdateProtocol.ACK_DATA -> data(ack)
            state == SendState.SENDING && ack.opcode == UpdateProtocol.ACK_END ->
                if (ack.result == 0) state = SendState.REBOOTING else fail(reason(ack.result))
            state == SendState.CONFIRMING && ack.opcode == UpdateProtocol.ACK_CONFIRM ->
                if (ack.result == 0) state = SendState.DONE   // else it has not run long enough yet: asked again when idle
        }
    }

    private fun data(ack: UpdateAck) {
        if (ack.result != 0 && ack.result != UpdateProtocol.GAP) return fail(reason(ack.result))
        if (ack.received > acked) rewinds = 0
        else if (ack.result == UpdateProtocol.GAP && ++rewinds >= 20) return fail("Bluetooth kept losing data. Move the phone closer and try again.")
        acked = ack.received.coerceIn(0, image.size)
        progress = (acked.toLong() * 100 / image.size).toInt()
        if (acked >= image.size) end() else window()
    }

    private fun end() {
        endSent = true
        transport.control(UpdateProtocol.end())
    }

    /** Called every few seconds with nothing heard: resend, and give up after six silences in a row. */
    fun onIdle() {
        if (state == SendState.CONFIRMING) return transport.control(UpdateProtocol.confirm())
        if (state != SendState.SENDING) return
        if (++idles >= 6) return fail("The boot stopped answering. It keeps its old version.")
        if (acked >= image.size) end() else window()
    }

    /** Boot details read after a restart. What the boot says it runs outranks what this side concluded, so a late
     *  sight of the new build also clears an earlier failure. Only a boot whose sensor is streaming is confirmed. */
    fun onBootInfo(info: BootInfo, sensorStreaming: Boolean = true) {
        val restarted = state == SendState.REBOOTING || state == SendState.CONFIRMING
        if (!restarted && state != SendState.FAILED) return
        if (info.buildNumber != buildNumber) {
            if (restarted && (sensorStreaming || dropped)) fail("The boot went back to the previous version.")
            return
        }
        noSensor = info.onTrial && !sensorStreaming
        if (noSensor) return
        error = null
        if (info.onTrial) { state = SendState.CONFIRMING; transport.control(UpdateProtocol.confirm()) }
        else state = SendState.DONE
    }

    /** A drop ends a transfer (the boot abandons it too). Once `end` has gone the boot may be restarting, so
     *  only what it says after reconnecting can tell. */
    fun onDisconnected() {
        if (endSent) dropped = true
        if (state == SendState.SENDING && endSent) state = SendState.REBOOTING
        else if (state == SendState.SENDING) fail("Bluetooth dropped. The boot keeps its old version. Try again.")
        else if (state == SendState.CONFIRMING) state = SendState.REBOOTING   // confirm again after reconnecting
    }

    /** The restart and confirmation have taken too long. */
    fun timeOut() = fail(
        if (noSensor) "The boot runs the new version but has no sensor readings, so it cannot be confirmed. Check the sensor."
        else "The boot has not come back yet. Leave it switched on: it returns to the old version by itself.")

    fun fail(message: String) {
        // With the link up the boot would otherwise stay in update mode, refusing to record.
        if (state == SendState.SENDING) transport.control(UpdateProtocol.abort())
        state = SendState.FAILED
        error = message
    }

    private fun window() {
        var offset = acked
        var sent = 0
        while (sent < WINDOW && offset < image.size) {
            transport.data(UpdateProtocol.block(offset, image, blockSize))
            offset += blockSize
            sent++
        }
    }

    private fun reason(code: Int) = when (code) {
        1 -> "This boot is recording. Stop first."
        2 -> "Recover the recording on this boot first."
        3 -> "Charge the boot first."
        4 -> "The download looks damaged. Download it again."
        6 -> "This update was not signed for this boot."
        7 -> "The boot could not write the update."
        9 -> "The boot already has a newer version."
        10 -> "The boot is still testing its last update. Try again in a few minutes."
        else -> "The boot refused the update."
    }

    private companion object { const val WINDOW = 16 }
}
