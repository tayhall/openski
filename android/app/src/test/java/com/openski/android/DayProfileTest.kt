package com.openski.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DayProfileTest {
    private fun fix(ms: Long, alt: Double?, baro: Double? = null) = DayFix(GpsFix(ms, 46.0, 7.0, alt, null, 5f, 8f), baro)
    private val spans = listOf(ProfileSpan(0, 50_000, SegmentKind.LIFT), ProfileSpan(50_000, 100_000, SegmentKind.DESCENT))

    @Test fun theDayIsThinnedIntoStepsThatKnowWhatTheyWere() {
        val points = DayProfile.build((0..100).map { fix(it * 1000L, if (it <= 50) 2000.0 + it else 2100.0 - it) }, spans, steps = 10)
        assertEquals(10, points.size)
        assertEquals(0f, points.first().at, 0.06f)
        assertEquals(SegmentKind.LIFT, points.first().kind)
        assertEquals(SegmentKind.DESCENT, points.last().kind)
        assertTrue(points[4].altM > points.first().altM && points[4].altM > points.last().altM)
    }

    @Test fun aSignalGapLeavesAHoleRatherThanAnInventedSlope() {
        val points = DayProfile.build(listOf(fix(0, 2000.0), fix(1_000, 2000.0), fix(99_000, 1000.0), fix(100_000, 1000.0)), spans, steps = 10)
        assertEquals(2, points.size)
        assertTrue(points[1].at - points[0].at > 0.5f)
    }

    @Test fun theBarometerIsUsedAloneWhenThePhoneHasOne() {
        val points = DayProfile.build(listOf(fix(0, 5000.0, baro = 2000.0), fix(1_000, 5000.0), fix(2_000, 5000.0, baro = 2000.0)), spans, steps = 1)
        assertEquals(2000.0, points.single().altM, 0.0)
    }

    @Test fun nothingToDrawGivesNothing() {
        assertTrue(DayProfile.build(emptyList(), spans).isEmpty())
        assertTrue(DayProfile.build(listOf(fix(0, null), fix(1_000, null)), spans).isEmpty())
    }
}
