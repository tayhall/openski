package com.openski.android

/**
 * Reads every stored ski day for the season view. Boot numbers are not read: the season is the phone's GPS only.
 * Call from a background thread. A finished day does not change, so its figures are kept between visits; the key
 * carries the resort because a map changes how a day is split.
 */
object SeasonSource {
    private val finished = java.util.concurrent.ConcurrentHashMap<String, DayFigures>()

    fun load(store: LocalSessionStore): SeasonStats {
        val days = DayStore(store)
        val resorts = ResortStore(store)
        return SeasonStats.build(days.list().map { day ->
            val key = "${day.id}|${day.resortId}|${day.endedAtMs}|${day.title}"
            finished[key] ?: run {
                val map = day.resortId?.let(resorts::resort)
                    ?.let { r -> resorts.ways(r.id).map { it.way }.takeIf { it.isNotEmpty() }?.let(::ResortMap) }
                val report = SkiDayReport.build(days.fixes(day.id), map)
                val figures = DayFigures(day.id, day.title, day.startedAtMs, report.totals.descendedM,
                    report.segments.filter { it.kind == SegmentKind.DESCENT }
                        .map { RunFigure(it.number, it.segment.distanceM, it.segment.topSpeedMps) })
                if (!day.open) finished[key] = figures
                figures
            }
        })
    }
}
