package com.openski.android

/**
 * Reads every stored ski day for the season view. Boot numbers are not read: the season is the phone's GPS only.
 * Call from a background thread. Figures are kept between visits until the day gets a new fix or its resort map is
 * changed or downloaded again.
 */
object SeasonSource {
    private val cached = java.util.concurrent.ConcurrentHashMap<String, DayFigures>()

    fun load(store: LocalSessionStore): SeasonStats {
        val days = DayStore(store)
        val resorts = ResortStore(store)
        return SeasonStats.build(days.list().map { day ->
            val resort = day.resortId?.let(resorts::resort)
            val key = "${day.id}|${day.resortId}|${resort?.fetchedAtMs}|${day.title}|${days.fixCount(day.id)}|${days.lastFixTime(day.id)}"
            cached[key] ?: run {
                val map = resort
                    ?.let { r -> resorts.ways(r.id).map { it.way }.takeIf { it.isNotEmpty() }?.let(::ResortMap) }
                val report = SkiDayReport.build(days.fixes(day.id), map)
                val figures = DayFigures(day.id, day.title, day.startedAtMs, report.totals.descendedM,
                    report.segments.filter { it.kind == SegmentKind.DESCENT }
                        .map { RunFigure(it.number, it.segment.distanceM, it.segment.topSpeedMps) })
                cached[key] = figures
                figures
            }
        })
    }
}
