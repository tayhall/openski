package com.openski.android

/** One run as the season view needs it. [number] is the run's number within its day. */
data class RunFigure(val number: Int, val distanceM: Double, val topSpeedMps: Double?)

/** One recorded day. [descendedM] is null without usable altitude. */
data class DayFigures(val id: String, val title: String, val startedAtMs: Long, val descendedM: Double?, val runs: List<RunFigure>)

/** A record and where it was set; [run] is null when the record belongs to a whole day. */
data class Best(val value: Double, val dayId: String, val startedAtMs: Long, val run: Int?)

data class DayRow(val id: String, val title: String, val startedAtMs: Long, val runs: Int, val descendedM: Double?,
                  val distanceM: Double, val topSpeedMps: Double?)

/** Every ski day together, from the phone's GPS. A day without a run does not count. Nothing unmeasured reads as zero. */
data class SeasonStats(
    val days: Int, val runs: Int, val descendedM: Double?, val distanceM: Double,
    val topSpeed: Best?, val longestRun: Best?, val biggestDay: Best?,
    /** Newest first. */
    val rows: List<DayRow>,
    /** Days with runs but no usable altitude, which [descendedM] therefore leaves out. */
    val daysWithoutHeight: Int,
) {
    companion object {
        fun build(all: List<DayFigures>): SeasonStats {
            val skied = all.filter { it.runs.isNotEmpty() }.sortedByDescending { it.startedAtMs }
            fun bestRun(value: (RunFigure) -> Double?) = skied
                .flatMap { d -> d.runs.mapNotNull { r -> value(r)?.takeIf { it.isFinite() && it > 0 }?.let { Best(it, d.id, d.startedAtMs, r.number) } } }
                .maxByOrNull { it.value }
            val vertical = skied.mapNotNull { d -> d.descendedM?.takeIf { it.isFinite() } }
            return SeasonStats(
                skied.size, skied.sumOf { it.runs.size },
                if (vertical.isEmpty()) null else vertical.sum(),
                skied.sumOf { d -> d.runs.sumOf { it.distanceM } },
                bestRun { it.topSpeedMps }, bestRun { it.distanceM },
                skied.mapNotNull { d -> d.descendedM?.takeIf { it.isFinite() && it > 0 }?.let { Best(it, d.id, d.startedAtMs, null) } }
                    .maxByOrNull { it.value },
                skied.map { d -> DayRow(d.id, d.title, d.startedAtMs, d.runs.size, d.descendedM, d.runs.sumOf { it.distanceM },
                    d.runs.mapNotNull { it.topSpeedMps?.takeIf { v -> v.isFinite() } }.maxOrNull()) },
                skied.size - vertical.size)
        }
    }
}
