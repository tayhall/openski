package com.openski.android

/** When a run, lift or rest happened, for colouring the day's height line. */
data class ProfileSpan(val startMs: Long, val endMs: Long, val kind: SegmentKind)

/** One step of the height line: [at] runs 0 to 1 over the day; [kind] is null between segments. */
data class ProfilePoint(val at: Float, val altM: Double, val kind: SegmentKind?)

/** The shape of a day: height against time, thinned to a drawable number of steps. A step without fixes is left out. */
object DayProfile {
    fun build(fixes: List<DayFix>, spans: List<ProfileSpan>, steps: Int = 240): List<ProfilePoint> {
        // One source for the whole line: mixing barometer and GPS heights would draw steps that never happened.
        val baro = fixes.any { it.baroAltM?.isFinite() == true }
        val heights = fixes.mapNotNull { f -> (if (baro) f.baroAltM else f.fix.altM)?.takeIf { it.isFinite() }?.let { f.fix.timeMs to it } }
        if (heights.isEmpty()) return emptyList()
        val start = heights.minOf { it.first }
        val length = (heights.maxOf { it.first } - start).coerceAtLeast(1L)
        val sum = DoubleArray(steps)
        val count = IntArray(steps)
        for ((ms, alt) in heights) {
            val i = ((ms - start) * steps / length).toInt().coerceIn(0, steps - 1)
            sum[i] += alt; count[i]++
        }
        return (0 until steps).filter { count[it] > 0 }.map { i ->
            val at = (i + 0.5f) / steps
            val ms = start + (at.toDouble() * length).toLong()
            ProfilePoint(at, sum[i] / count[i], spans.firstOrNull { ms >= it.startMs && ms <= it.endMs }?.kind)
        }
    }
}
