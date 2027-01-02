package com.openski.android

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

        fun build(fixes: List<GpsFix>, spans: List<ProfileSpan>, ways: List<ResortWay>, width: Float, height: Float): DayMap? {
            if (fixes.size < 2 || width <= 0 || height <= 0) return null
            val frame = LocalFrame.around(fixes.map { LatLon(it.lat, it.lon) })
            val xs = fixes.map { frame.x(it.lon) }
            val ys = fixes.map { frame.y(it.lat) }
            val left = xs.min(); val right = xs.max(); val bottom = ys.min(); val top = ys.max()
            if (max(right - left, top - bottom) < MIN_SIZE_M) return null
            val scale = min(width / max(right - left, 1.0), height / max(top - bottom, 1.0))
            fun place(x: Double, y: Double) = MapPoint(
                (width / 2 + (x - (left + right) / 2) * scale).toFloat(),
                (height / 2 - (y - (bottom + top) / 2) * scale).toFloat())

            val lines = ArrayList<MapLine>()
            var current = ArrayList<MapPoint>()
            var kind: SegmentKind? = null
            fun close() { if (current.size > 1) lines.add(MapLine(kind, current)); current = ArrayList() }
            fixes.forEachIndexed { i, f ->
                val now = spans.firstOrNull { f.timeMs >= it.startMs && f.timeMs <= it.endMs }?.kind
                val point = place(xs[i], ys[i])
                if (i > 0 && f.timeMs - fixes[i - 1].timeMs > GAP_MS) close()
                else if (now != kind && current.isNotEmpty()) {
                    // The stretches meet: the old one ends where the new one starts.
                    val last = current.last()
                    close()
                    current.add(last)
                }
                kind = now
                current.add(point)
            }
            close()
            return DayMap(lines, ways.map { w ->
                MapWay(w.kind == WayKind.LIFT, w.difficulty, w.points.map { place(frame.x(it.lon), frame.y(it.lat)) })
            })
        }
    }
}
