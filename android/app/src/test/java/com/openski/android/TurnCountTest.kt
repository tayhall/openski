package com.openski.android

import org.junit.Assert.assertEquals
import org.junit.Test

class TurnCountTest {
    @Test fun bothBootsWatchTheSameTurnSoItCountsOnce() = assertEquals(38, mapOf("L" to 38, "R" to 37).skierTurns())
    @Test fun oneBootIsEnough() = assertEquals(19, mapOf("L" to 0, "R" to 19).skierTurns())
    @Test fun noBootsNoTurns() = assertEquals(0, emptyMap<String, Int>().skierTurns())
}
