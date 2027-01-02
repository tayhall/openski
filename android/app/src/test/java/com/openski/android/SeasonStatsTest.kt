package com.openski.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeasonStatsTest {
    private fun run(number: Int, distanceM: Double, topMps: Double?) = RunFigure(number, distanceM, topMps)
    private fun day(id: String, startedAtMs: Long, descendedM: Double?, vararg runs: RunFigure) =
        DayFigures(id, "Day $id", startedAtMs, descendedM, runs.toList())

    private val monday = day("mon", 1_000, 3100.0, run(1, 900.0, 15.0), run(2, 4200.0, 17.0))
    private val tuesday = day("tue", 2_000, 3900.0, run(1, 1100.0, 12.0), run(5, 2000.0, 19.7))

    @Test fun totalsAddUpEveryDayThatHasARun() {
        val s = SeasonStats.build(listOf(monday, day("flat", 3_000, 0.0), tuesday))
        assertEquals(2, s.days)
        assertEquals(4, s.runs)
        assertEquals(7000.0, s.descendedM!!, 0.0)
        assertEquals(8200.0, s.distanceM, 0.0)
    }

    @Test fun bestsSayWhichDayAndRun() {
        val s = SeasonStats.build(listOf(monday, tuesday))
        assertEquals(Best(19.7, "tue", 2_000, 5), s.topSpeed)
        assertEquals(Best(4200.0, "mon", 1_000, 2), s.longestRun)
        assertEquals(Best(3900.0, "tue", 2_000, null), s.biggestDay)
    }

    @Test fun theNewestDayComesFirst() {
        assertEquals(listOf("tue", "mon"), SeasonStats.build(listOf(monday, tuesday)).rows.map { it.id })
        assertEquals(19.7, SeasonStats.build(listOf(monday, tuesday)).rows.first().topSpeedMps!!, 0.0)
    }

    @Test fun whatWasNotMeasuredStaysEmptyRatherThanZero() {
        val s = SeasonStats.build(listOf(day("gpx", 1_000, null, run(1, 500.0, null))))
        assertNull(s.descendedM); assertNull(s.topSpeed); assertNull(s.biggestDay)
        assertEquals(1, s.runs)
        assertEquals(1, s.daysWithoutHeight)
        // A total that leaves days out has to say so.
        assertEquals(1, SeasonStats.build(listOf(monday, day("gpx", 5_000, null, run(1, 500.0, null)))).daysWithoutHeight)
        val none = SeasonStats.build(emptyList())
        assertEquals(0, none.days); assertNull(none.descendedM); assertNull(none.longestRun)
    }
}
