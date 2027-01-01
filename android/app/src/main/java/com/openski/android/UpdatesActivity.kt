package com.openski.android

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.widget.LinearLayout
import android.widget.ScrollView
import java.io.File
import java.util.concurrent.Executors

/** Download a release while there is signal, then send it to each connected boot. */
class UpdatesActivity : Activity() {
    private var service: SensorSessionService? = null
    private var bound = false
    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val releases by lazy { ReleaseClient(File(filesDir, "release")) }
    private var release: Release? = null
    private var latest: Release? = null
    private var message = ""
    private var busy = false

    private val status by lazy { Snow.text(this, "", Snow.Type.BODY) }
    private val download by lazy { Snow.button(this, "Get latest build (needs signal)", Snow.ButtonKind.PRIMARY) { fetchLatest() } }
    private val appUpdate by lazy { Snow.button(this, "", Snow.ButtonKind.SECONDARY) { openApk() } }
    private val bootText = mutableMapOf<String, android.widget.TextView>()
    private val bootButton = mutableMapOf<String, android.widget.Button>()

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = (binder as? SensorSessionService.LocalBinder)?.service
            if (android.os.Build.VERSION.SDK_INT < 31 ||
                checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                service?.connectForUpdates()
        }
        override fun onServiceDisconnected(name: ComponentName?) { service = null }
    }
    private val refresh = object : Runnable {
        override fun run() { render(); handler.postDelayed(this, 1000) }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Snow.configureWindow(this)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = Snow.dp(this@UpdatesActivity, 20)
            setPadding(pad, pad, pad, pad)
        }
        fun add(view: android.view.View, top: Int = 12) = column.addView(view, Snow.fullWidth(0, this, top))
        add(Snow.text(this, "Updates", Snow.Type.HERO))
        add(Snow.text(this, "First get the latest build while you have signal. Then install it on the phone and on each boot; boots need no signal.", Snow.Type.BODY, Snow.INK_SOFT))
        add(status, 16); add(download); add(appUpdate)
        listOf("L", "R").forEach { side ->
            val text = Snow.text(this, "", Snow.Type.BODY)
            val button = Snow.button(this, "Update ${name(side).lowercase()}", Snow.ButtonKind.SECONDARY) { send(side) }
            bootText[side] = text; bootButton[side] = button
            add(text, 24); add(button)
        }
        val screen = Snow.screen(this, ScrollView(this).apply { addView(column) })
        SkiUi.applyInsets(screen)
        setContentView(screen)
        release = releases.stored()
    }

    override fun onStart() {
        super.onStart()
        bound = bindService(Intent(this, SensorSessionService::class.java), connection, Context.BIND_AUTO_CREATE)
        handler.post(refresh)
    }

    override fun onStop() {
        handler.removeCallbacks(refresh)
        if (bound) { unbindService(connection); bound = false }
        service = null
        super.onStop()
    }

    override fun onDestroy() { io.shutdown(); super.onDestroy() }

    private val installed by lazy {
        @Suppress("DEPRECATION") packageManager.getPackageInfo(packageName, 0).versionCode.toLong()
    }
    private fun available(held: Release?) = held?.firmware?.firstOrNull()?.buildNumber  // app and boot share it

    private fun name(side: String) = if (side == "L") "Left boot" else "Right boot"

    private fun fetchLatest() {
        busy = true; message = "Checking…"; render()
        io.execute {
            val result = runCatching {
                val found = releases.latest() ?: error("No release has been published yet.")
                releases.download(found)
                found
            }
            runOnUiThread {
                busy = false
                result.onSuccess { latest = it; release = releases.stored(); message = "Got ${available(it)?.let(UpdateText::build) ?: it.build}." }
                    .onFailure { message = "Could not download: ${it.message}. What you already have is kept." }
                render()
            }
        }
    }

    private fun openApk() {
        val url = (latest ?: release)?.apkUrl ?: return
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: android.content.ActivityNotFoundException) { message = "No browser to download with." }
    }

    private fun imageFor(info: BootInfo?) = release?.firmware?.firstOrNull { it.target == info?.target }

    private fun send(side: String) {
        val connected = service ?: return
        val image = imageFor(connected.bootInfo(side)) ?: return
        val bytes = runCatching { releases.image(image) }.getOrElse { message = "The download is missing. Get it again."; return }
        connected.startUpdate(side, bytes, image.signature, image.buildNumber)?.let { message = it }
        render()
    }

    private fun render() {
        val held = release
        val ready = available(held)
        status.text = listOfNotNull(UpdateText.appNow(installed),
            "Downloaded to this phone: " + (ready?.let { "${UpdateText.build(it)} (${held?.build})" } ?: "nothing yet"),
            message.ifEmpty { null }).joinToString("\n")
        download.isEnabled = !busy
        appUpdate.text = UpdateText.appButton(installed, ready)
        appUpdate.isEnabled = (latest ?: held)?.apkUrl != null && ready != null && ready > installed
        listOf("L", "R").forEach { side ->
            val info = service?.bootInfo(side)
            val sender = service?.updateStatus(side)
            val image = imageFor(info)
            val blocker = service?.updateBlocker(side)
            val state = when (sender?.state) {
                SendState.SENDING -> "Sending ${sender.progress}%. Keep the phone close."
                SendState.REBOOTING, SendState.CONFIRMING -> "Restarting and checking the new version…"
                SendState.DONE -> "Updated."
                SendState.FAILED -> sender.error
                else -> null
            }
            val current = when {
                info == null && service?.connectedSides()?.contains(side) != true -> "Not connected. Switch the boot on and keep it close."
                info == null -> "Connected. It needs one update from the PC before the phone can update it."
                else -> "\n" + UpdateText.bootLines(info.buildNumber, image?.buildNumber)
            }
            bootButton[side]?.text = UpdateText.bootButton(name(side), info?.buildNumber, image?.buildNumber)
            // The end of the address is what tells two boots apart; it is printed nowhere else on this screen.
            val tail = service?.assignedAddress(side)?.takeLast(5)?.let { " (ends $it)" }.orEmpty()
            bootText[side]?.text = listOfNotNull("${name(side)}$tail: $current", state,
                blocker?.takeIf { info != null && image != null && image.buildNumber > info.buildNumber && state == null }).joinToString("\n")
            bootButton[side]?.isEnabled = info != null && image != null && image.buildNumber > info.buildNumber && blocker == null
        }
    }
}
