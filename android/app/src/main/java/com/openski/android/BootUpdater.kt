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

    val busy get() = senders.values.any { it.state != SendState.DONE && it.state != SendState.FAILED }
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
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, TICK_MS)
    }

    fun onReady(side: String) {
        streaming.remove(side)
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
            changed()
            return
        }
        infos[side] = UpdateProtocol.decodeInfo(bytes) ?: return
        deliver(side)
    }

    /** A boot is only confirmed once it is both back and reading its sensor. */
    private fun deliver(side: String) {
        val info = infos[side] ?: return
        if (side !in streaming) return
        val sender = senders[side]
        if (sender?.state == SendState.REBOOTING) sender.onBootInfo(info)
        // The app was restarted part way: what is on trial and streaming is still accepted.
        else if (info.onTrial && (sender == null || sender.state == SendState.FAILED)) client(side)?.writeUpdateControl(UpdateProtocol.confirm())
        changed()
    }

    private val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            senders.forEach { (side, sender) ->
                if (sender.state == SendState.SENDING) {
                    if (now - (heard[side] ?: now) >= TICK_MS) sender.onIdle()
                } else if (sender.state == SendState.REBOOTING || sender.state == SendState.CONFIRMING) {
                    sender.onIdle()   // repeats a confirmation the boot was not ready for
                    if (now - restartingSince.getOrPut(side) { now } >= RESTART_LIMIT_MS)
                        sender.fail("The boot did not come back. Switch it off and on.")
                }
            }
            changed()
            if (busy) handler.postDelayed(this, TICK_MS)
        }
    }

    private fun changed() {
        if (busy == wasBusy) return
        wasBusy = busy
        onBusy(busy)
    }

    private companion object {
        const val TICK_MS = 5_000L
        const val RESTART_LIMIT_MS = 90_000L
    }
}
