package com.openski.android

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class MapPoint(val x: Float, val y: Float)

/** One unbroken stretch of the day's track; [kind] is null between segments. */
data class MapLine(val kind: SegmentKind?, val points: List<MapPoint>)

/** A piste or lift from the downloaded resort map, placed in the same view. */
data class MapWay(val lift: Boolean, val difficulty: String?, val points: List<MapPoint>)

/**
 * The day laid out for drawing: north up, one scale both ways, fitted to the track (never to the resort, so the part
 * skied fills the view). Ways are placed in the same frame and left for the view to clip.
 */
data class DayMap(val track: List<MapLine>, val ways: List<MapWay>) {
    companion object {
        /** A longer silence than this is a hole in the line, not a straight bit of skiing. */
        private const val GAP_MS = 15_000L
        /** A track smaller than this is standing about, not a map. */
        private const val MIN_SIZE_M = 30.0
        /** The view never shows less ground than this across, so a short walk is not blown up to fill it. */
        private const val MIN_SPAN_M = 100.0
        /** Looser than the run figures' limit: a deep valley still draws, an indoor guess a kilometre out does not. */
        private const val MAX_ACCURACY_M = 50f
        /** Points closer than this (px) to the one before cannot be seen. */
        private const val MIN_STEP_PX = 1f

        private fun drawable(fixes: List<GpsFix>) = fixes.filter {
            it.lat.isFinite() && it.lon.isFinite() && (it.accuracyM == RunTrack.UNKNOWN_ACCURACY_M || !(it.accuracyM > MAX_ACCURACY_M))
        }

        private fun frameOf(fixes: List<GpsFix>) = LocalFrame.around(fixes.map { LatLon(it.lat, it.lon) })

        /** Whether there is enough movement to draw; [build] returns null exactly when this is false. */
        fun mappable(fixes: List<GpsFix>): Boolean {
            val usable = drawable(fixes)
            if (usable.size < 2) return false
            val frame = frameOf(usable)
            val xs = usable.map { frame.x(it.lon) }
            val ys = usable.map { frame.y(it.lat) }
            return max(xs.max() - xs.min(), ys.max() - ys.min()) >= MIN_SIZE_M
        }

        fun build(fixes: List<GpsFix>, spans: List<ProfileSpan>, ways: List<ResortWay>, width: Float, height: Float): DayMap? {
            if (width <= 0 || height <= 0 || !mappable(fixes)) return null
            val usable = drawable(fixes)
            val frame = frameOf(usable)
            val xs = usable.map { frame.x(it.lon) }
            val ys = usable.map { frame.y(it.lat) }
            val left = xs.min(); val right = xs.max(); val bottom = ys.min(); val top = ys.max()
            val scale = min(width / max(right - left, MIN_SPAN_M), height / max(top - bottom, MIN_SPAN_M))
            fun place(x: Double, y: Double) = MapPoint(
                (width / 2 + (x - (left + right) / 2) * scale).toFloat(),
                (height / 2 - (y - (bottom + top) / 2) * scale).toFloat())

            val lines = ArrayList<MapLine>()
            var current = ArrayList<MapPoint>()
            var latest: MapPoint? = null // The newest point, even when too close to the last kept one to be in the line.
            var kind: SegmentKind? = null
            fun add(point: MapPoint) {
                val kept = current.lastOrNull()
                if (kept == null || hypot(point.x - kept.x, point.y - kept.y) >= MIN_STEP_PX) current.add(point)
                latest = point
            }
            fun close() {
                latest?.let { if (current.isNotEmpty() && current.last() != it) current.add(it) }
                if (current.size > 1) lines.add(MapLine(kind, current))
                current = ArrayList(); latest = null
            }
            usable.forEachIndexed { i, f ->
                val now = spans.firstOrNull { f.timeMs >= it.startMs && f.timeMs <= it.endMs }?.kind
                if (i > 0 && f.timeMs - usable[i - 1].timeMs > GAP_MS) close()
                else if (now != kind && latest != null) {
                    // The stretches meet: the old one ends where the new one starts.
                    val last = latest!!
                    close()
                    add(last)
                }
                kind = now
                add(place(xs[i], ys[i]))
            }
            close()

            val marginX = width / 10
            val marginY = height / 10
            return DayMap(lines, ways.mapNotNull { w ->
                val points = w.points.map { place(frame.x(it.lon), frame.y(it.lat)) }
                val outOfView = points.isEmpty() || points.all { it.x < -marginX } || points.all { it.x > width + marginX } ||
                    points.all { it.y < -marginY } || points.all { it.y > height + marginY }
                if (outOfView) null else MapWay(w.kind == WayKind.LIFT, w.difficulty, points)
            })
        }
    }
}
