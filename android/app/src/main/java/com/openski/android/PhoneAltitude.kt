package com.openski.android

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * The phone's height while a run is going, for noticing the lift. Uses the barometer; on a phone without one, the
 * average of the last half minute of GPS altitudes (much noisier, and only while GPS is recording).
 */
class PhoneAltitude(context: Context) {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val barometer = manager?.getDefaultSensor(Sensor.TYPE_PRESSURE)
    private val pressure = BaroWindow()
    private val gps = ArrayDeque<Pair<Long, Double>>()
    private var listening = false
    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            event.values.firstOrNull()?.let { pressure.add(it.toDouble(), SystemClock.elapsedRealtime()) }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun start() {
        gps.clear()
        if (!listening && barometer != null) {
            listening = manager?.registerListener(listener, barometer, DayTrackingConfig.BARO_PERIOD_US, Handler(Looper.getMainLooper())) == true
        }
    }

    fun stop() {
        if (listening) manager?.unregisterListener(listener)
        listening = false
        gps.clear()
    }

    fun onFix(fix: GpsFix) {
        val altitude = fix.altM ?: return
        val now = SystemClock.elapsedRealtime()
        gps.addLast(now to altitude)
        while (now - gps.first().first > GPS_WINDOW_MS) gps.removeFirst()
    }

    /** Null when there is nothing recent to go on. */
    fun altitudeM(): Double? {
        val now = SystemClock.elapsedRealtime()
        if (listening) return pressure.altitudeAt(now)
        val recent = gps.filter { now - it.first <= GPS_WINDOW_MS }
        return if (recent.isEmpty()) null else recent.sumOf { it.second } / recent.size
    }

    private companion object {
        const val GPS_WINDOW_MS = 30_000L
    }
}
