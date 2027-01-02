package com.openski.android

import android.os.Handler
import android.os.SystemClock

/** Runs firmware transfers over the service's boot links, and confirms a boot's new firmware once it is back and
 *  streaming. [onBusy] tells the service when it must stay alive. Main thread only. */
class BootUpdater(
    private val handler: Handler,
    private val client: (String) -> BleSensorClient?,
    private val onBusy: (Boolean) -> Unit,
) {
    private val senders = mutableMapOf<String, FirmwareSender>()
    private val infos = mutableMapOf<String, BootInfo>()
    private val streaming = mutableSetOf<String>()
    private val heard = mutableMapOf<String, Long>()
    private val restartingSince = mutableMapOf<String, Long>()
    private var wasBusy = false

    /** A transfer or restart is under way, or a boot is still on trial. */
    val busy get() = blocker != null
    val blocker: String? get() = UpdateBlock.reason(transferStates(), trialSides(), linkedSides())
    val runBlocker: String? get() = UpdateBlock.runReason(transferStates(), trialSides(), linkedSides())
    private fun transferStates() = senders.mapValues { it.value.state }
    private fun trialSides() = infos.filterValues { it.onTrial }.keys
    private fun linkedSides() = listOf("L", "R").filter { client(it) != null }.toSet()
    fun info(side: String) = infos[side]
    fun sender(side: String) = senders[side]

    fun start(side: String, image: ByteArray, signature: ByteArray, buildNumber: Long) {
        val link = client(side) ?: return
        val sender = FirmwareSender(image, signature, buildNumber, link.updateBlockSize, object : UpdateTransport {
            override fun control(bytes: ByteArray) { client(side)?.writeUpdateControl(bytes) }
            override fun data(bytes: ByteArray) { client(side)?.writeUpdateData(bytes) }
        })
        senders[side] = sender
        restartingSince.remove(side)
        heard[side] = SystemClock.elapsedRealtime()
        link.holdHighPriority(true)
        sender.start()
        changed()
    }

    fun onReady(side: String) {
        streaming.remove(side)
        infos.remove(side)
        client(side)?.readUpdateInfo()
    }

    fun onLiveSample(side: String) { if (streaming.add(side)) deliver(side) }

    fun onDisconnected(side: String) {
        infos.remove(side)
        streaming.remove(side)
        senders[side]?.onDisconnected()
        changed()
    }

    fun onBytes(side: String, bytes: ByteArray) {
        val ack = UpdateProtocol.decodeAck(bytes)
        if (ack != null) {
            heard[side] = SystemClock.elapsedRealtime()
            if (ack.result == UpdateProtocol.GAP) client(side)?.dropQueuedUpdateData()
            senders[side]?.onAck(ack)
            if (ack.opcode == UpdateProtocol.ACK_CONFIRM) client(side)?.readUpdateInfo()
            changed()
            return
        }
        infos[side] = UpdateProtocol.decodeInfo(bytes) ?: return
        deliver(side)
    }

    /** A boot is only confirmed once it is both back and reading its sensor. */
    private fun deliver(side: String) {
        val info = infos[side] ?: return
        val sender = senders[side]
        sender?.onBootInfo(info, side in streaming)
        if (side in streaming) {
            // Whatever this app remembers, a boot on trial that is streaming gets confirmed. A refusal (it has not
            // run long enough) is retried each time the details are read again.
            if (info.onTrial && sender?.state != SendState.CONFIRMING) client(side)?.writeUpdateControl(UpdateProtocol.confirm())
        }
        changed()
    }

    private val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            senders.forEach { (side, sender) ->
                if (sender.state == SendState.SENDING) {
                    if (now - (heard[side] ?: now) >= TICK_MS) sender.onIdle()
                } else if (sender.state == SendState.REBOOTING || sender.state == SendState.CONFIRMING) {
                    if (now - restartingSince.getOrPut(side) { now } >= RESTART_LIMIT_MS)
                        sender.timeOut()
                }
            }
            // Details are read again while a boot is restarting or on trial.
            (senders.filterValues { it.state == SendState.REBOOTING || it.state == SendState.CONFIRMING }.keys +
                infos.filterValues { it.onTrial }.keys).forEach { client(it)?.readUpdateInfo() }
            changed()
            if (busy) handler.postDelayed(this, TICK_MS)
        }
    }

    private fun changed() {
        if (busy == wasBusy) return
        wasBusy = busy
        handler.removeCallbacks(tick)
        if (busy) handler.postDelayed(tick, TICK_MS)
        onBusy(busy)
    }

    private companion object {
        const val TICK_MS = 5_000L
        const val RESTART_LIMIT_MS = 90_000L
    }
}
