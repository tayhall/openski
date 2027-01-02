package com.openski.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DayMapTest {
    private val spans = listOf(ProfileSpan(0, 10_000, SegmentKind.DESCENT), ProfileSpan(20_000, 30_000, SegmentKind.LIFT))
    private fun fix(ms: Long, lat: Double, lon: Double) = GpsFix(ms, lat, lon, null, null, 5f, 8f)
    // About 111 m north and, at 60 degrees, 111 m east.
    private val square = listOf(fix(0, 60.0, 10.0), fix(1_000, 60.001, 10.002), fix(25_000, 60.001, 10.0))

    @Test fun theTrackFillsTheViewKeepingItsShape() {
        val map = DayMap.build(square, spans, emptyList(), width = 100f, height = 200f)!!
        val all = map.track.flatMap { it.points }
        val w = all.maxOf { it.x } - all.minOf { it.x }
        val h = all.maxOf { it.y } - all.minOf { it.y }
        assertEquals(100f, w, 0.5f)
        assertEquals(100f, h, 1.5f)
        assertEquals("north is up", true, map.track.first().points[1].y < map.track.first().points[0].y)
    }

    @Test fun eachStretchKnowsWhatItWasAndAGapBreaksTheLine() {
        val map = DayMap.build(square + fix(26_000, 60.0, 10.0), spans, emptyList(), 100f, 100f)!!
        assertEquals(listOf(SegmentKind.DESCENT, SegmentKind.LIFT), map.track.map { it.kind })
        assertTrue(map.track.all { it.points.size >= 2 })
    }

    @Test fun pistesFarFromTheDayDoNotShrinkIt() {
        val far = ResortWay(1, WayKind.PISTE, "Far", null, "blue", null, listOf(LatLon(61.0, 11.0), LatLon(61.1, 11.1)))
        val map = DayMap.build(square, spans, listOf(far), 100f, 100f)!!
        val all = map.track.flatMap { it.points }
        assertEquals(100f, all.maxOf { it.x } - all.minOf { it.x }, 0.5f)
    }

    @Test fun aFixTheGpsItselfDistrustsDoesNotStretchTheMap() {
        val indoors = GpsFix(2_000, 60.02, 10.0, null, null, 1500f, null)
        assertEquals(DayMap.build(square, spans, emptyList(), 100f, 100f)!!.track,
            DayMap.build(square.take(2) + indoors + square.drop(2), spans, emptyList(), 100f, 100f)!!.track)
    }

    @Test fun aFixWithUnreportedAccuracyIsStillDrawn() {
        val unknown = square.map { it.copy(accuracyM = RunTrack.UNKNOWN_ACCURACY_M) }
        assertTrue(DayMap.mappable(unknown))
    }

    @Test fun pointsTooCloseToSeeAreDroppedButTheEndsStay() {
        val dense = (0..1000).map { fix(it * 10L, 60.0 + it * 0.000001, 10.0) }
        val points = DayMap.build(dense, emptyList(), emptyList(), 100f, 100f)!!.track.single().points
        assertTrue("${points.size} points for 100 px", points.size <= 102)
        assertEquals(100f, points.first().y - points.last().y, 0.5f)
    }

    @Test fun pistesEntirelyOutOfViewAreLeftOut() {
        val far = ResortWay(1, WayKind.PISTE, "Far", null, "blue", null, listOf(LatLon(61.0, 11.0), LatLon(61.1, 11.1)))
        val near = ResortWay(2, WayKind.PISTE, "Near", null, "red", null, listOf(LatLon(60.0, 10.0), LatLon(60.001, 10.001)))
        assertEquals(listOf("red"), DayMap.build(square, spans, listOf(far, near), 100f, 100f)!!.ways.map { it.difficulty })
    }

    @Test fun aShortWalkIsNotBlownUpToFillTheView() {
        val walk = listOf(fix(0, 60.0, 10.0), fix(1_000, 60.00045, 10.0)) // about 50 m
        val points = DayMap.build(walk, emptyList(), emptyList(), 100f, 100f)!!.track.single().points
        assertEquals(50f, points.first().y - points.last().y, 1f)
    }

    @Test fun aDayWithoutMovementHasNoMap() {
        assertEquals(false, DayMap.mappable(listOf(fix(0, 60.0, 10.0), fix(1_000, 60.0, 10.0))))
        assertEquals(null, DayMap.build(listOf(fix(0, 60.0, 10.0)), spans, emptyList(), 100f, 100f))
        assertEquals(null, DayMap.build(emptyList(), spans, emptyList(), 100f, 100f))
    }
}
