package com.openski.android

import org.junit.Assert.*
import org.junit.Test

class RunControllerTest {
    private class FakeBoots : RunBoots {
        val connectedSides = mutableSetOf("L", "R")
        val modes = mutableMapOf<String, Boolean?>("L" to false, "R" to false)
        val zeroedSides = mutableSetOf<String>()
        val retained = mutableSetOf<String>()
        val full = mutableSetOf<String>()
        val progress = mutableMapOf<String, Int?>()
        val calls = mutableListOf<String>()
        var earbuds = true
        var storage = true
        var beginReason: String? = null
        var silentReason: String? = null
        val restarts = mutableListOf<Boolean>()
        override fun coachingProblem() = silentReason
        val refuseMode = mutableSetOf<String>()
        var saved = false
        var failed = false
        var deferTraining = false
        var deferModes = false
        val pendingModes = mutableSetOf<String>()
        var extraIssues = emptyList<ReadinessIssue>()
        override fun preparationIssues() = extraIssues
        var altitude: Double? = null
        override fun altitudeM() = altitude
        override fun connected(side: String) = side in connectedSides
        override fun productionMode(side: String) = modes[side]
        override fun modeChangePending(side: String) = side in pendingModes
        override fun zeroed(side: String) = side in zeroedSides
        override fun flashRetained(side: String) = side in retained
        override fun flashFull(side: String) = side in full
        override fun setProduction(side: String, production: Boolean): Boolean {
            calls.add("mode $side $production")
            if (side in refuseMode) return false
            if (deferModes) { pendingModes.add(side); return true }
            if (!production && deferTraining) return true
            modes[side] = production
            return true
        }
        override fun zero(side: String) { calls.add("zero $side") }
        override fun beginSession(demo: Boolean, restart: Boolean): String? {
            restarts.add(restart)
            if (beginReason == null) calls.add("begin demo=$demo"); return beginReason
        }
        override fun endSession() { calls.add("end") }
        override fun saveProgress(side: String) = progress[side]
        val unsaved = mutableSetOf<String>()
        val failedSides = mutableSetOf<String>()
        override fun flashSaved(without: Set<String>) = saved && (unsaved - without).isEmpty()
        override fun flashSaveFailed(without: Set<String>) = failed || (failedSides - without).isNotEmpty()
        override fun earbudsReady() = earbuds
        override fun storageOk() = storage
    }

    private class FakeSink : RunSink {
        val started = mutableListOf<RunStartInfo>()
        val turns = mutableListOf<Triple<String, Int, Long>>()
        val verdicts = mutableListOf<Pair<String, Verdict>>()
        val ended = mutableListOf<RunEndInfo>()
        val fixes = mutableListOf<GpsFix>()
        override fun fix(fix: GpsFix) { fixes.add(fix) }
        override fun started(info: RunStartInfo) { started.add(info) }
        override fun halfTurn(side: String, event: SkiEvent, receivedMs: Long) { turns.add(Triple(side, event.sequence, receivedMs)) }
        override fun verdict(side: String, verdict: CoachVerdict, atMs: Long) { verdicts.add(side to verdict.verdict) }
        override fun ended(info: RunEndInfo) { ended.add(info) }
    }

    private class FakeLocation : RunLocation {
        override var problem: String? = null
        override var enabled = true
        var canStart = true
        var starts = 0
        var stops = 0
        override fun start(): Boolean { starts++; return canStart }
        override fun stop() { stops++ }
    }

    private val boots = FakeBoots()
    private val sink = FakeSink()
    private val run = RunController(boots, sink) { CoachSettings() }

    private fun event(sequence: Int, side: Boolean = true) =
        SkiEvent(sequence, 10_000L + sequence * 2000L, 1800, if (side) 20f else -20f, 100f, 15f, side, false, false, false)

    private fun verdict(kind: Verdict) = CoachVerdict(kind, 90, 90, 90, 90, 100, 2.0, 20.0, false)

    private fun startAndZero(now: Long = 0): Long {
        assertNull(run.start(now))
        boots.zeroedSides.addAll(listOf("L", "R"))
        run.tick(now + 1000)
        assertEquals(RunPhase.RUNNING, run.state(now + 1000).phase)
        return now + 1000
    }

    // readiness ---------------------------------------------------------------------------------------------

    @Test fun readyWhenEverythingIsInPlace() {
        assertTrue(run.readiness().ok)
        assertNull(run.readiness().reason)
    }

    @Test fun readinessReportsEveryBlockerWithItsResolution() {
        boots.connectedSides.clear(); boots.retained.add("R"); boots.earbuds = false; boots.storage = false
        val ready = run.readiness()
        assertFalse(ready.ok)
        assertEquals("Connect your left boot", ready.reason)
        assertEquals(listOf(PreparationAction.CONNECT, PreparationAction.CONNECT,
            PreparationAction.AUDIO, PreparationAction.STORAGE), ready.issues.map { it.action })
        assertEquals(listOf("L", "R"), ready.issues.filter { it.kind == IssueKind.CONNECTION }.map { it.side })
    }

    @Test fun mountingGuidanceDoesNotBlockRunsButCaptureConflictBlocksDemoToo() {
        boots.extraIssues = listOf(ReadinessIssue(IssueKind.MOUNTING, "Set mounting for drills", PreparationAction.MOUNTING, "L", IssueSeverity.GUIDANCE))
        assertTrue(run.readiness().ok)
        boots.extraIssues += ReadinessIssue(IssueKind.CAPTURE_CONFLICT, "Finish practice", PreparationAction.RETURN_TO_CAPTURE)
        assertFalse(run.readiness().ok)
        assertFalse(run.readiness(true).ok)
        assertEquals("Finish practice", run.start(0, demoRun = true))
        assertTrue(boots.calls.isEmpty())
    }

    @Test fun queuedTrainingRestoreRemainsPendingUntilReportedModeConfirmsIt() {
        val start = startAndZero()
        boots.deferTraining = true
        run.stop(start + 1000); boots.saved = true; run.tick(start + 2000)
        assertEquals(true, boots.modes["L"])
        boots.calls.clear(); run.retryRestore()
        assertEquals(listOf("mode L false", "mode R false"), boots.calls)
        boots.modes["L"] = false; boots.modes["R"] = false
        boots.calls.clear(); run.retryRestore(); run.retryRestore()
        assertTrue(boots.calls.isEmpty())
    }

    @Test fun immediateCancelQueuesTrainingBehindTheUnacknowledgedOnSnowCommand() {
        boots.deferModes = true
        assertNull(run.start(0))
        assertEquals(false, boots.modes["L"])
        boots.calls.clear()
        run.cancel()
        assertEquals(listOf("mode L false", "mode R false"), boots.calls)

        // The old Training heartbeat is insufficient while mode commands remain pending.
        boots.calls.clear(); run.retryRestore()
        assertEquals(listOf("mode L false", "mode R false"), boots.calls)
        boots.modes["L"] = true; boots.modes["R"] = true
        boots.calls.clear(); run.retryRestore()
        assertEquals(listOf("mode L false", "mode R false"), boots.calls)

        // Acknowledgement of the restoring command completes the obligation without more writes.
        boots.modes["L"] = false; boots.modes["R"] = false
        boots.pendingModes.clear()
        boots.calls.clear(); run.retryRestore(); run.retryRestore()
        assertTrue(boots.calls.isEmpty())
    }

    @Test fun eachMissingConditionGivesItsOwnReason() {
        boots.connectedSides.clear()
        assertEquals("Connect your left boot", run.readiness().reason)
        boots.connectedSides.addAll(listOf("L", "R")); boots.retained.add("R")
        assertTrue(run.readiness().reason!!.contains("right boot still holds an unsaved recording"))
        boots.retained.clear(); boots.earbuds = false
        assertTrue(run.readiness().reason!!.contains("earbuds"))
        boots.earbuds = true; boots.storage = false
        assertTrue(run.readiness().reason!!.contains("storage"))
    }

    @Test fun theStateReportsWhoIsConnectedAndWhetherTheEarbudsAreIn() {
        boots.connectedSides.remove("R"); boots.earbuds = false
        val state = run.state(0)
        assertEquals(mapOf("L" to true, "R" to false), state.connected)
        assertFalse(state.earbuds)
    }

    @Test fun demoSkipsTheBootChecksButNotTheEarbuds() {
        boots.connectedSides.clear(); boots.retained.add("L")
        assertTrue(run.readiness(forDemo = true).ok)
        boots.earbuds = false
        assertFalse(run.readiness(forDemo = true).ok)
    }

    @Test fun startRefusesWithTheReasonAndTouchesNothing() {
        boots.connectedSides.clear()
        assertEquals("Connect your left boot", run.start(0))
        assertTrue(boots.calls.isEmpty())
        assertEquals(RunPhase.READY, run.state(0).phase)
    }

    // zeroing -----------------------------------------------------------------------------------------------

    @Test fun startSwitchesToOnSnowAndZeroesBothBoots() {
        assertNull(run.start(0))
        assertEquals(listOf("mode L true", "zero L", "mode R true", "zero R"), boots.calls)
        assertEquals(RunPhase.ZEROING, run.state(0).phase)
        assertEquals("Stand upright. Hold still.", run.state(0).message)
    }

    @Test fun waitsForBothBootsToZeroBeforeRunning() {
        run.start(0)
        boots.zeroedSides.add("L")
        run.tick(2000)
        assertEquals(RunPhase.ZEROING, run.state(2000).phase)
        assertFalse(boots.calls.contains("begin demo=false"))
        boots.zeroedSides.add("R")
        run.tick(3000)
        assertEquals(RunPhase.RUNNING, run.state(3000).phase)
        assertTrue(boots.calls.contains("begin demo=false"))
        val info = sink.started.single()
        assertEquals(3000L, info.startedAtMs)
        assertEquals(CoachSettings().targetLabel(), info.targetLabel)
        assertEquals(mapOf("L" to false, "R" to false), info.modeBefore)
    }

    @Test fun aConnectedBootThatHasNotZeroedHoldsTheRunAndSaysHowToGoOn() {
        run.start(0)
        boots.zeroedSides.add("L")
        run.tick(15_000)
        run.tick(60_000)
        val state = run.state(60_000)
        assertEquals(RunPhase.ZEROING, state.phase)
        assertTrue(state.zeroTimedOut)
        assertFalse(boots.calls.contains("begin demo=false"))
        assertTrue(state.message, state.message.startsWith("The right boot has not zeroed"))
        assertTrue(state.message, state.message.contains("switch it off"))
    }

    @Test fun whenNoBootZeroesItTimesOutNamedAndRetryResends() {
        run.start(0)
        run.tick(15_000)
        val state = run.state(15_000)
        assertEquals(RunPhase.ZEROING, state.phase)
        assertTrue(state.zeroTimedOut)
        assertTrue(state.message, state.message.contains("left and right boot has not zeroed"))
        boots.calls.clear()
        run.retryZero(16_000)
        assertEquals(listOf("zero L", "zero R"), boots.calls)
        assertFalse(run.state(16_000).zeroTimedOut)
        boots.zeroedSides.addAll(listOf("L", "R"))
        run.tick(17_000)
        assertEquals(RunPhase.RUNNING, run.state(17_000).phase)
    }

    @Test fun cancelRestoresOnlyTheModesTheRunChanged() {
        boots.modes["L"] = true            // already on snow before the run
        run.start(0)
        boots.calls.clear()
        run.cancel()
        assertEquals(listOf("mode R false"), boots.calls)
        assertEquals(RunPhase.READY, run.state(0).phase)
    }

    @Test fun aSessionThatCannotStartReturnsToReadyWithTheReasonAndRestoresTheMode() {
        boots.beginReason = "Connect earbuds first"
        run.start(0)
        boots.zeroedSides.addAll(listOf("L", "R"))
        boots.calls.clear()
        run.tick(1000)
        val state = run.state(1000)
        assertEquals(RunPhase.READY, state.phase)
        assertEquals("Connect earbuds first", state.message)
        assertEquals(listOf("mode L false", "mode R false"), boots.calls.filter { it.startsWith("mode") })
        assertTrue(sink.started.isEmpty())
    }

    // running and ending ------------------------------------------------------------------------------------

    @Test fun aQuietSpellNoLongerEndsTheRun() {
        val t0 = startAndZero()
        run.tick(t0 + 10 * 60_000)
        assertEquals(RunPhase.RUNNING, run.state(t0 + 10 * 60_000).phase)
    }

    // one boot ----------------------------------------------------------------------------------------------

    @Test fun oneConnectedBootIsEnoughAndTheMissingOneIsOnlyNoted() {
        boots.connectedSides.remove("R"); boots.retained.add("R")
        val ready = run.readiness()
        assertTrue(ready.ok)
        assertEquals(listOf(IssueSeverity.GUIDANCE), ready.issues.map { it.severity })
        assertTrue(ready.issues.single().message.contains("left boot only"))
    }

    @Test fun aOneBootRunZeroesAndSwitchesOnlyThatBootAndShowsNoLostLink() {
        boots.connectedSides.remove("R")
        assertNull(run.start(0))
        assertEquals(listOf("mode L true", "zero L"), boots.calls)
        boots.zeroedSides.add("L")
        run.tick(1000)
        assertEquals(RunPhase.RUNNING, run.phase())
        run.tick(2000)
        assertNull(run.state(2000).banner)
        run.stop(3000)
        assertTrue(sink.ended.single().gaps.isEmpty())
    }

    @Test fun aBootThatDiesHoldsTheUploadForAMinuteThenTheOtherCarriesOn() {
        val t0 = startAndZero()
        at(1000.0, t0 + 1000); at(1020.0, t0 + 2000)
        boots.saved = true; boots.unsaved.add("R"); boots.connectedSides.remove("R")
        run.tick(t0 + 3000)
        run.tick(t0 + 62_999)
        assertEquals(RunPhase.SAVING, run.phase())
        run.tick(t0 + 63_000)
        assertEquals(RunPhase.RUNNING, run.phase())
    }

    @Test fun aFailureOnADisconnectedBootDoesNotEndTheRun() {
        val t0 = startAndZero()
        at(1000.0, t0 + 1000); at(1020.0, t0 + 2000)
        boots.connectedSides.remove("R"); boots.failedSides.add("R")
        run.tick(t0 + 3000)
        assertEquals(RunPhase.SAVING, run.phase())
    }

    @Test fun finishingWithoutADeadBootSaysItsDataWasNotCollected() {
        val t0 = startAndZero()
        boots.connectedSides.remove("R"); boots.unsaved.add("R"); boots.saved = true
        run.stop(t0 + 1000)
        run.tick(t0 + 2000)
        run.tick(t0 + 62_000)
        assertEquals(RunPhase.DONE, run.phase())
        assertTrue(run.state(t0 + 62_000).message.contains("right boot"))
    }

    // pieces ------------------------------------------------------------------------------------------------

    private fun at(altitude: Double, nowMs: Long) { boots.altitude = altitude; run.tick(nowMs) }

    @Test fun aClimbOfTwentyMetresUploadsAndALittleLessDoesNot() {
        val t0 = startAndZero()
        at(1000.0, t0 + 1000); at(1019.9, t0 + 2000)
        assertEquals(RunPhase.RUNNING, run.phase())
        at(1020.0, t0 + 3000)
        assertEquals(RunPhase.SAVING, run.phase())
        assertEquals(RunEnd.CLIMB, sink.ended.single().endedBy)
        assertTrue(run.state(t0 + 3000).continuing)
    }

    @Test fun theClimbIsMeasuredFromTheLowestPointReached() {
        val t0 = startAndZero()
        at(1000.0, t0 + 1000); at(900.0, t0 + 2000); at(919.0, t0 + 3000)
        assertEquals(RunPhase.RUNNING, run.phase())
        at(920.0, t0 + 4000)
        assertEquals(RunPhase.SAVING, run.phase())
    }

    @Test fun twentyFiveMinutesUploadsWithNoClimbAtAll() {
        val t0 = startAndZero()
        run.tick(t0 + 25 * 60_000 - 1)
        assertEquals(RunPhase.RUNNING, run.phase())
        run.tick(t0 + 25 * 60_000)
        assertEquals(RunPhase.SAVING, run.phase())
        assertEquals(RunEnd.LIMIT, sink.ended.single().endedBy)
    }

    @Test fun recordingRestartsAsANewPieceWithoutTouchingTheModes() {
        val t0 = startAndZero()
        at(1000.0, t0 + 1000); at(1020.0, t0 + 2000)
        boots.calls.clear(); boots.saved = true
        run.tick(t0 + 30_000)
        assertEquals(RunPhase.RUNNING, run.phase())
        assertEquals(listOf("begin demo=false"), boots.calls)
        assertEquals(t0 + 30_000, sink.started.last().startedAtMs)
        assertEquals(2, sink.started.size)
    }

    @Test fun stillRidingTheLiftDoesNotUploadAgainUntilTheSkierHasGoneDown() {
        val t0 = startAndZero()
        at(1000.0, t0 + 1000); at(1020.0, t0 + 2000)
        boots.saved = true
        at(1060.0, t0 + 3000)                       // restarts, still climbing
        boots.saved = false
        at(1200.0, t0 + 4000)
        assertEquals(RunPhase.RUNNING, run.phase())
        at(1191.0, t0 + 5000); at(1215.0, t0 + 6000)    // 9 m down is not yet going down
        assertEquals(RunPhase.RUNNING, run.phase())
        at(1205.0, t0 + 7000); at(1224.0, t0 + 8000)
        assertEquals(RunPhase.RUNNING, run.phase())
        at(1225.0, t0 + 9000)
        assertEquals(RunPhase.SAVING, run.phase())
    }

    @Test fun theNextPieceRecordsWithoutCoachingAndSaysSo() {
        val t0 = startAndZero()
        at(1000.0, t0 + 1000); at(1020.0, t0 + 2000)
        boots.saved = true; boots.silentReason = "Connect earbuds"
        run.tick(t0 + 3000)
        assertEquals(RunPhase.RUNNING, run.phase())
        assertEquals("Recording without coaching sounds: Connect earbuds", run.state(t0 + 3000).message)
        assertEquals(listOf(false, true), boots.restarts)
    }

    @Test fun stopDuringAnAutomaticUploadFinishesWithoutRestarting() {
        val t0 = startAndZero()
        at(1000.0, t0 + 1000); at(1020.0, t0 + 2000)
        run.stop(t0 + 3000)
        assertFalse(run.state(t0 + 3000).continuing)
        boots.saved = true
        run.tick(t0 + 4000)
        assertEquals(RunPhase.DONE, run.phase())
        assertEquals(1, sink.started.size)
        assertEquals(RunEnd.MANUAL, run.state(t0 + 4000).summary!!.endedBy)
        assertEquals(false, boots.modes["L"])
    }

    @Test fun aFailedUploadDoesNotRecordOverTheData() {
        val t0 = startAndZero()
        at(1000.0, t0 + 1000); at(1020.0, t0 + 2000)
        boots.failed = true
        run.tick(t0 + 3000)
        assertEquals(RunPhase.DONE, run.phase())
        assertEquals(1, sink.started.size)
    }

    @Test fun withNoBootConnectedItWaitsBeforeRestarting() {
        val t0 = startAndZero()
        at(1000.0, t0 + 1000); at(1020.0, t0 + 2000)
        boots.saved = true; boots.connectedSides.clear()
        run.tick(t0 + 3000)
        assertEquals(RunPhase.SAVING, run.phase())
        boots.connectedSides.add("L")
        run.tick(t0 + 4000)
        assertEquals(RunPhase.RUNNING, run.phase())
    }

    @Test fun aRestartThatIsRefusedEndsTheRunWithTheReason() {
        val t0 = startAndZero()
        at(1000.0, t0 + 1000); at(1020.0, t0 + 2000)
        boots.saved = true; boots.beginReason = "Connect earbuds"
        run.tick(t0 + 3000)
        assertEquals(RunPhase.DONE, run.phase())
        assertTrue(run.state(t0 + 3000).message.contains("Connect earbuds"))
        assertEquals(false, boots.modes["L"])
    }

    @Test fun theSummaryCoversEveryPieceAndGpsStaysOnBetweenThem() {
        val location = FakeLocation()
        val pieces = RunController(boots, sink, location) { CoachSettings() }
        assertNull(pieces.start(0))
        boots.zeroedSides.addAll(listOf("L", "R"))
        pieces.tick(1000)
        pieces.onHalfTurn("L", event(1), 2000)
        boots.altitude = 1000.0; pieces.tick(3000)
        boots.altitude = 1020.0; pieces.tick(4000)
        assertEquals(0, location.stops)
        boots.saved = true; pieces.tick(5000)
        pieces.onHalfTurn("L", event(2), 6000)
        pieces.stop(7000)
        assertNull(sink.ended.last().gaps.firstOrNull())
        pieces.tick(8000)
        val summary = pieces.state(8000).summary!!
        assertEquals(2, summary.turns["L"])
        assertEquals(6000L, summary.durationMs)
        assertEquals(1, location.stops)
    }

    @Test fun manualStopEndsWithManualAndStopWithNoRunDoesNothing() {
        run.stop(0)
        assertTrue(boots.calls.isEmpty())
        val t0 = startAndZero()
        run.stop(t0 + 5000)
        assertEquals(RunEnd.MANUAL, sink.ended.single().endedBy)
        assertEquals(RunPhase.SAVING, run.state(t0 + 5000).phase)
    }

    @Test fun aHalfTurnOverTenSecondsIsStoredButNotCounted() {
        val t0 = startAndZero()
        run.onHalfTurn("L", event(1).copy(durationMs = 65_535), t0 + 1000)
        run.onHalfTurn("L", event(2), t0 + 3000)
        assertEquals(1, run.state(t0 + 3000).turns["L"])
        assertEquals(2, sink.turns.size)
    }

    @Test fun eventsAndVerdictsReachTheSinkOnlyWhileRunning() {
        run.onHalfTurn("L", event(1), 0)                 // not started
        val t0 = startAndZero()
        run.onHalfTurn("L", event(2), t0 + 1000)
        run.onHalfTurn("R", event(3, side = false), t0 + 3000)
        run.onVerdict("L", verdict(Verdict.POSITIVE), t0 + 4000)
        run.stop(t0 + 5000)
        run.onHalfTurn("L", event(4), t0 + 6000)         // after the run
        run.onVerdict("L", verdict(Verdict.NEGATIVE), t0 + 6000)
        assertEquals(listOf(Triple("L", 2, t0 + 1000), Triple("R", 3, t0 + 3000)), sink.turns)
        assertEquals(listOf("L" to Verdict.POSITIVE), sink.verdicts)
    }

    // losses ------------------------------------------------------------------------------------------------

    @Test fun aDroppedBootShowsABannerAndDoesNotEndTheRun() {
        val t0 = startAndZero()
        boots.connectedSides.remove("L")
        run.tick(t0 + 2000)
        val state = run.state(t0 + 3000)
        assertEquals(RunPhase.RUNNING, state.phase)
        assertEquals("The left boot lost its link. Reconnecting", state.banner)
        boots.connectedSides.add("L")
        run.tick(t0 + 7000)
        assertNull(run.state(t0 + 8000).banner)
        run.stop(t0 + 9000)
        assertEquals(RunGap("L", t0 + 2000, t0 + 7000), sink.ended.single().gaps.single())
    }

    @Test fun aGapStillOpenAtTheEndIsClosedThere() {
        val t0 = startAndZero()
        boots.connectedSides.remove("R")
        run.tick(t0 + 2000)
        run.stop(t0 + 6000)
        assertEquals(RunGap("R", t0 + 2000, t0 + 6000), sink.ended.single().gaps.single())
    }

    @Test fun aBootAlreadyDownWhenTheRunBeginsIsRecordedAsAGap() {
        run.start(0)
        boots.zeroedSides.addAll(listOf("L", "R"))
        boots.connectedSides.remove("R")      // drops during zeroing, still down when the run begins
        run.tick(1000)
        run.tick(1500)
        boots.connectedSides.add("R")
        run.tick(4500)
        run.stop(5000)
        assertEquals(RunGap("R", 1500, 4500), sink.ended.single().gaps.single())
    }

    @Test fun bothBootsOutOfRangeDoNotEndTheRun() {
        val t0 = startAndZero()
        boots.connectedSides.clear()
        run.tick(t0 + 60_000)
        assertEquals(RunPhase.RUNNING, run.phase())
    }

    // saving and done ---------------------------------------------------------------------------------------

    @Test fun savingShowsProgressAndTheModeIsRestoredOnlyAfterTheFlashIsSaved() {
        val t0 = startAndZero()
        run.onHalfTurn("L", event(1), t0 + 1000)
        run.onHalfTurn("R", event(2, side = false), t0 + 3000)
        run.onVerdict("L", verdict(Verdict.POSITIVE), t0 + 4000)
        run.onVerdict("L", verdict(Verdict.NEGATIVE), t0 + 5000)
        run.onVerdict("L", verdict(Verdict.NONE), t0 + 6000)
        run.stop(t0 + 7000)
        boots.progress["L"] = 40; boots.progress["R"] = 12
        boots.calls.clear()
        run.tick(t0 + 8000)
        val saving = run.state(t0 + 8000)
        assertEquals(RunPhase.SAVING, saving.phase)
        assertEquals(mapOf<String, Int?>("L" to 40, "R" to 12), saving.saveProgress)
        assertTrue(boots.calls.none { it.startsWith("mode") })       // not yet
        boots.saved = true
        run.tick(t0 + 9000)
        val done = run.state(t0 + 9000)
        assertEquals(RunPhase.DONE, done.phase)
        assertEquals(listOf("mode L false", "mode R false"), boots.calls.filter { it.startsWith("mode") })
        val summary = done.summary!!
        assertEquals(mapOf("L" to 1, "R" to 1), summary.turns)
        assertEquals(Triple(1, 1, 1), Triple(summary.matched, summary.offTarget, summary.unclear))
        assertEquals(7000L, summary.durationMs)
        assertEquals(RunEnd.MANUAL, summary.endedBy)
        assertFalse(summary.rawDataCapped)
    }

    @Test fun aBootAlreadyOnSnowIsLeftOnSnow() {
        boots.modes["L"] = true
        val t0 = startAndZero()
        run.stop(t0 + 1000)
        boots.saved = true
        run.tick(t0 + 2000)
        assertEquals(true, boots.modes["L"])
        assertEquals(false, boots.modes["R"])
    }

    @Test fun aRestoreThatCannotBeDeliveredIsRetriedWhenTheBootReturns() {
        val t0 = startAndZero()
        run.stop(t0 + 1000)
        boots.refuseMode.add("L")
        boots.saved = true
        boots.calls.clear()
        run.tick(t0 + 2000)
        assertEquals(RunPhase.DONE, run.state(t0 + 2000).phase)
        assertEquals(true, boots.modes["L"])          // the command was refused, so L is still on snow
        assertEquals(false, boots.modes["R"])
        boots.refuseMode.clear()
        boots.calls.clear()
        run.retryRestore()
        assertEquals(listOf("mode L false"), boots.calls)
        assertEquals(false, boots.modes["L"])
        boots.calls.clear()
        run.retryRestore()                            // nothing left to do
        assertTrue(boots.calls.isEmpty())
    }

    @Test fun aRestoreStillPendingWhenTheNextRunStartsIsStillHonouredAfterThatRun() {
        val t0 = startAndZero()
        run.stop(t0 + 1000)
        boots.refuseMode.add("L"); boots.saved = true
        run.tick(t0 + 2000)
        boots.refuseMode.clear()
        run.reset()
        assertNull(run.start(t0 + 3000))
        boots.zeroedSides.addAll(listOf("L", "R"))
        run.tick(t0 + 4000)
        run.stop(t0 + 5000)
        boots.saved = true
        run.tick(t0 + 6000)
        assertEquals(false, boots.modes["L"])         // back to training, as it was before the first run
    }

    @Test fun savingCanBeLeftToFinishLaterWithoutTouchingTheModes() {
        val t0 = startAndZero()
        run.stop(t0 + 1000)
        boots.calls.clear()
        run.abandonSave(t0 + 2000)
        val state = run.state(t0 + 2000)
        assertEquals(RunPhase.DONE, state.phase)
        assertTrue(state.message.contains("carries on in the background"))
        assertTrue(boots.calls.none { it.startsWith("mode") })
        assertNotNull(state.summary)
    }

    @Test fun savingThatNeverFinishesGivesUpAfterThirtyMinutes() {
        val t0 = startAndZero()
        run.stop(t0 + 1000)
        run.tick(t0 + 1000 + RunController.SAVE_TIMEOUT_MS - 1)
        assertEquals(RunPhase.SAVING, run.state(t0 + 1000 + RunController.SAVE_TIMEOUT_MS - 1).phase)
        run.tick(t0 + 1000 + RunController.SAVE_TIMEOUT_MS)
        assertEquals(RunPhase.DONE, run.state(t0 + 1000 + RunController.SAVE_TIMEOUT_MS).phase)
    }

    @Test fun theCheapPhaseAccessorMatchesTheState() {
        assertEquals(RunPhase.READY, run.phase())
        run.start(0)
        assertEquals(RunPhase.ZEROING, run.phase())
    }

    @Test fun aFailedSaveKeepsTheBootsAsTheyAreAndSaysSo() {
        val t0 = startAndZero()
        run.stop(t0 + 1000)
        boots.failed = true
        boots.calls.clear()
        run.tick(t0 + 2000)
        val state = run.state(t0 + 2000)
        assertEquals(RunPhase.DONE, state.phase)
        assertTrue(state.message.contains("Saving did not finish"))
        assertTrue(boots.calls.none { it.startsWith("mode") })
        assertNotNull(state.summary)
    }

    @Test fun theSummaryNotesAFullFlashAndGapSeconds() {
        val t0 = startAndZero()
        boots.connectedSides.remove("L")
        run.tick(t0 + 1000)
        boots.connectedSides.add("L")
        run.tick(t0 + 41_000)
        run.stop(t0 + 50_000)
        boots.full.add("R"); boots.saved = true
        run.tick(t0 + 51_000)
        val summary = run.state(t0 + 51_000).summary!!
        assertTrue(summary.rawDataCapped)
        assertEquals(40, summary.gapSeconds)
    }

    @Test fun doneGoesBackToReadyWithAFreshRun() {
        val t0 = startAndZero()
        run.stop(t0 + 1000); boots.saved = true; run.tick(t0 + 2000)
        run.reset()
        val state = run.state(t0 + 3000)
        assertEquals(RunPhase.READY, state.phase)
        assertNull(state.summary)
        assertEquals(mapOf("L" to 0, "R" to 0), state.turns)
    }

    // demo and the mode switch ------------------------------------------------------------------------------

    @Test fun aDemoRunNeedsNoBootsAndSendsNoCommands() {
        boots.connectedSides.clear()
        assertNull(run.start(0, demoRun = true))
        run.tick(1000)
        assertEquals(RunPhase.RUNNING, run.state(1000).phase)
        run.onHalfTurn("L", event(1), 2000)
        run.stop(3000)
        run.tick(4000)
        val saving = run.state(4000)
        assertEquals(RunPhase.SAVING, saving.phase)
        assertEquals(16, saving.saveProgress["L"])      // 1000 ms of 6000
        run.tick(3000 + RunController.DEMO_SAVE_MS)
        assertEquals(RunPhase.DONE, run.state(3000 + RunController.DEMO_SAVE_MS).phase)
        assertTrue(boots.calls.none { it.startsWith("mode") || it.startsWith("zero") })
        assertFalse(run.state(10_000).summary!!.rawDataCapped)
    }

    @Test fun theModeSwitchOnlyActsOutsideARunAndOnlyOnConnectedBoots() {
        boots.connectedSides.remove("R")
        run.setOnSnowMode(true)
        assertEquals(listOf("mode L true"), boots.calls)
        boots.calls.clear()
        run.start(0)                      // fails: right boot missing
        boots.connectedSides.add("R")
        run.start(0)
        boots.calls.clear()
        run.setOnSnowMode(false)          // zeroing: ignored
        assertTrue(boots.calls.isEmpty())
    }

    // GPS ---------------------------------------------------------------------------------------------------

    private fun fix(seconds: Int) = GpsFix(seconds * 1000L, 46.0 + seconds * 0.0001, 7.0, null, 8.0, 5f, null)

    private fun gpsRun(location: FakeLocation) = RunController(boots, sink, location) { CoachSettings() }

    @Test fun gpsStartsWithTheRunStopsWhenItEndsAndFeedsTheSummary() {
        val location = FakeLocation()
        val controller = gpsRun(location)
        assertNull(controller.start(0))
        assertEquals(1, location.starts)                       // started while the app is still on screen
        controller.onFix(fix(0))                               // during zeroing: ignored
        boots.zeroedSides.addAll(listOf("L", "R"))
        controller.tick(1000)
        assertTrue(sink.started.single().gps)
        (1..5).forEach { controller.onFix(fix(it)) }
        assertEquals(5, sink.fixes.size)
        controller.stop(10_000)
        assertEquals(1, location.stops)
        boots.saved = true
        controller.tick(11_000)
        val summary = controller.state(11_000).summary!!
        assertTrue(summary.gps)
        assertEquals(5, summary.track!!.usableFixes)
    }

    @Test fun aDemoRunNeverStartsGps() {
        val location = FakeLocation()
        val controller = gpsRun(location)
        assertNull(controller.start(0, demoRun = true))
        controller.tick(1000)
        controller.onFix(fix(1))
        assertEquals(0, location.starts)
        assertTrue(sink.fixes.isEmpty())
        assertFalse(sink.started.single().gps)
    }

    @Test fun theSwitchOffMeansGpsIsNotStarted() {
        val location = FakeLocation().apply { enabled = false }
        val controller = gpsRun(location)
        assertNull(controller.start(0))
        assertEquals(0, location.starts)
        boots.zeroedSides.addAll(listOf("L", "R"))
        controller.tick(1000)
        assertFalse(sink.started.single().gps)
    }

    @Test fun refusedPermissionStillRunsAndRecordsNothing() {
        val location = FakeLocation().apply { canStart = false }
        val controller = gpsRun(location)
        assertNull(controller.start(0))
        boots.zeroedSides.addAll(listOf("L", "R"))
        controller.tick(1000)
        controller.onFix(fix(2))
        assertFalse(sink.started.single().gps)
        assertTrue(sink.fixes.isEmpty())
        controller.stop(5000)
        boots.saved = true
        controller.tick(6000)
        val summary = controller.state(6000).summary!!
        assertFalse(summary.gps)
        assertNull(summary.track)
    }

    @Test fun theSummaryKeepsTheReasonGpsDidNotStart() {
        val location = FakeLocation().apply { canStart = false; problem = "location permission not granted" }
        val controller = gpsRun(location)
        assertNull(controller.start(0))
        boots.zeroedSides.addAll(listOf("L", "R"))
        controller.tick(1000)
        controller.stop(5000)
        boots.saved = true
        controller.tick(6000)
        assertEquals("No GPS: location permission not granted", controller.state(6000).summary!!.gpsProblem)

        val off = FakeLocation().apply { enabled = false }
        val second = RunController(FakeBoots().apply { zeroedSides.addAll(listOf("L", "R")); saved = true }, FakeSink(), off) { CoachSettings() }
        assertNull(second.start(0)); second.tick(1000); second.stop(5000); second.tick(6000)
        assertEquals("GPS was switched off for this run", second.state(6000).summary!!.gpsProblem)
    }

    @Test fun cancellingWhileZeroingStopsGps() {
        val location = FakeLocation()
        val controller = gpsRun(location)
        assertNull(controller.start(0))
        controller.cancel()
        assertEquals(1, location.stops)
    }

    @Test fun aRunThatCannotBeginStopsGps() {
        val location = FakeLocation()
        val controller = gpsRun(location)
        assertNull(controller.start(0))
        boots.beginReason = "Could not start recording."
        boots.zeroedSides.addAll(listOf("L", "R"))
        controller.tick(1000)
        assertEquals(RunPhase.READY, controller.state(1000).phase)
        assertEquals(1, location.stops)
    }

    @Test fun aStalledZeroStopsGpsAndRetryStartsItAgain() {
        val location = FakeLocation()
        val controller = gpsRun(location)
        assertNull(controller.start(0))
        controller.tick(RunController.ZERO_TIMEOUT_MS + 1)
        assertTrue(controller.state(RunController.ZERO_TIMEOUT_MS + 1).zeroTimedOut)
        assertEquals(1, location.stops)
        controller.retryZero(20_000)
        assertEquals(2, location.starts)
        boots.zeroedSides.addAll(listOf("L", "R"))
        controller.tick(21_000)
        assertTrue(sink.started.single().gps)
    }

    @Test fun aLateZeroAfterTheTimeoutStillTriesGpsOnce() {
        val location = FakeLocation()
        val controller = gpsRun(location)
        assertNull(controller.start(0))
        controller.tick(RunController.ZERO_TIMEOUT_MS + 1)
        boots.zeroedSides.addAll(listOf("L", "R"))
        controller.tick(RunController.ZERO_TIMEOUT_MS + 2000)
        assertEquals(2, location.starts)
        assertTrue(sink.started.single().gps)
    }
}
