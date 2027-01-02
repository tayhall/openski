package com.openski.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** After a still spell a boot reports the first movement as a half-turn lasting a minute or more. */
class LongHalfTurnTest {
    private fun event(sequence: Int, durationMs: Int, positive: Boolean = sequence % 2 == 0) =
        SkiEvent(sequence, 10_000L + sequence * 2000L, durationMs, if (positive) 20f else -20f, 100f, 15f, positive, false, false, false)

    @Test fun overTenSecondsIsNotATurn() {
        assertTrue(isTurn(10_000))
        assertEquals(false, isTurn(10_001))
        assertEquals(false, isTurn(65_535))
    }

    @Test fun theCoachNeverJudgesOne() {
        val verdicts = mutableListOf<CoachVerdict>()
        val coach = CoachSession(CoachSettings()) { _, v -> verdicts.add(v) }
        coach.onEvent("R", event(0, 65_535))
        assertEquals(null, coach.bootInUse())   // it does not even choose the boot to follow
        (1..4).forEach { coach.onEvent("L", event(it, 1800)) }
        assertEquals(1, verdicts.size)
    }

    @Test fun theRunComparisonLeavesItOut() {
        val rows = listOf(65_535, 1000, 1000).mapIndexed { i, duration ->
            RunEventRow("L", i, i * 2000L, duration, 20f, 100f, 15f, 0, i * 2000L + 1000) }
        val comparison = RunComparisons.build(RunData(rows, emptyList(), null), demo = false)
        assertEquals(2, comparison.numbers.turns)
    }
}
