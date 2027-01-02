package com.openski.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoachStreakTest {
    private val streak = CoachStreak()
    private fun good(halfTurns: Int = 4) = streak.add(Verdict.POSITIVE, halfTurns)
    private fun poor() = streak.add(Verdict.NEGATIVE, 4)

    @Test fun fiveAndTenTurnCyclesEachHaveAReward() {
        assertNull(good()); assertNull(good())
        assertEquals(StreakReward.FIVE, good())   // 12 half-turns: past 5 cycles
        assertNull(good())
        assertEquals(StreakReward.TEN, good())    // 20
    }

    @Test fun afterTenTheBigRewardRepeatsEveryTenCycles() {
        val rewards = (1..15).mapNotNull { good() }   // 60 half-turns
        assertEquals(listOf(StreakReward.FIVE, StreakReward.TEN, StreakReward.TEN, StreakReward.TEN), rewards)
    }

    @Test fun oneSlipIsForgivenAndEachGoodGroupEarnsThatAgain() {
        good(); good(); assertNull(poor())
        assertEquals(StreakReward.FIVE, good())
        poor(); good()
        assertEquals(StreakReward.TEN, good())
    }

    @Test fun twoSlipsWithoutAGoodGroupBetweenStartAgain() {
        good(); good(); poor()
        streak.add(Verdict.NONE, 4)   // middling: neither a slip nor a recovery
        poor()
        assertNull(good()); assertNull(good())
        assertEquals(StreakReward.FIVE, good())
    }

    @Test fun aStopStartsAgain() {
        good(); good(); streak.reset()
        assertNull(good())
    }

    @Test fun theTwoRewardsSoundDifferent() {
        assertNotEquals(ToneSynth.streakFive().toList(), ToneSynth.streakTen().toList())
        assertNotEquals(ToneSynth.streakFive().toList(), ToneSynth.chirpPositive().toList())
    }
}
