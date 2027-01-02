package com.openski.android

enum class RunPhase { READY, ZEROING, RUNNING, SAVING, DONE }
/** Why a piece of a run ended. QUIET is no longer produced; it stays for runs already stored. */
enum class RunEnd { QUIET, MANUAL, ERROR, CLIMB, LIMIT }

/** Notices the phone going uphill: true once per climb, and not again until the skier has gone down. */
class ClimbDetector {
    private var armed = true
    private var low: Double? = null
    private var high = 0.0

    fun add(altitudeM: Double): Boolean {
        if (!armed) {
            high = maxOf(high, altitudeM)
            if (high - altitudeM >= REARM_DESCENT_M) { armed = true; low = altitudeM }
            return false
        }
        val from = minOf(low ?: altitudeM, altitudeM).also { low = it }
        if (altitudeM - from < CLIMB_M) return false
        armed = false
        high = altitudeM
        return true
    }

    companion object {
        const val CLIMB_M = 20.0
        const val REARM_DESCENT_M = 10.0
    }
}

/** What the run needs from the boots and the phone. The service implements it; tests fake it. Sides are "L" and "R". */
interface RunBoots {
    fun connected(side: String): Boolean
    /** True if the boot is in on-snow mode, false for training mode, null if not known yet. */
    fun productionMode(side: String): Boolean?
    fun zeroed(side: String): Boolean
    /** An earlier recording is still on the boot's flash. */
    fun flashRetained(side: String): Boolean
    /** The boot's flash filled up during this run. */
    fun flashFull(side: String): Boolean
    /** Sends the mode to the boot. False if it could not be delivered (the boot is not connected). */
    fun setProduction(side: String, production: Boolean): Boolean
    /** A queued mode command still awaits the boot's acknowledgement. */
    fun modeChangePending(side: String): Boolean = false
    fun zero(side: String)
    /** Starts the phone session (which starts each boot's recorder) and coaching. Null if it started, otherwise the reason it could not. */
    fun beginSession(demo: Boolean, restart: Boolean): String?
    /** Why the piece just begun has no coaching sounds, or null when it has them. */
    fun coachingProblem(): String? = null
    /** Stops the phone session and coaching; the existing recovery then saves the boots' flash. */
    fun endSession()
    /** Percent of this boot's flash downloaded, or null when nothing is downloading. */
    fun saveProgress(side: String): Int?
    /** Every boot's flash for this run is downloaded, checked and erased. */
    fun flashSaved(without: Set<String> = emptySet()): Boolean
    fun flashSaveFailed(without: Set<String> = emptySet()): Boolean
    fun earbudsReady(): Boolean
    fun storageOk(): Boolean
    fun preparationIssues(): List<ReadinessIssue> = emptyList()
    /** The phone's height in metres, only differences matter. Null when it cannot tell. */
    fun altitudeM(): Double? = null
}

/** Phone location for a run. The service implements it; tests fake it. */
interface RunLocation {
    /** The skier's switch: whether runs should record GPS. */
    val enabled: Boolean
    /** Starts listening while the app is on screen. False if it cannot (permission refused, location off). */
    fun start(): Boolean
    /** Safe to call more than once. */
    fun stop()
    /** Why [start] failed, in words for the skier, or null when unknown. */
    val problem: String? get() = null
}

object NoLocation : RunLocation {
    override val enabled = false
    override fun start() = false
    override fun stop() = Unit
}

/** Turns the skier made: both boots watch the same turn, so the busier boot's count, not the two added. */
fun Map<String, Int>.skierTurns() = values.maxOrNull() ?: 0

data class RunGap(val side: String, val startMs: Long, val endMs: Long)
data class RunStartInfo(
    val startedAtMs: Long, val demo: Boolean, val target: CoachTarget, val targetLabel: String,
    val windowSize: Int, val coachBoot: String, val modeBefore: Map<String, Boolean?>,
    val gps: Boolean = false,
)
data class RunEndInfo(val endedAtMs: Long, val endedBy: RunEnd, val firstTurnMs: Long?, val lastTurnMs: Long?, val gaps: List<RunGap>)

/** Where a run's records go. The service writes them to the database as they arrive. */
interface RunSink {
    fun started(info: RunStartInfo)
    fun halfTurn(side: String, event: SkiEvent, receivedMs: Long)
    fun verdict(side: String, verdict: CoachVerdict, atMs: Long)
    fun ended(info: RunEndInfo)
    fun fix(fix: GpsFix) {}
}

data class Readiness(val ok: Boolean, val reason: String?, val issues: List<ReadinessIssue> = emptyList()) {
    companion object {
        fun from(issues: List<ReadinessIssue>): Readiness {
            val blocker = issues.firstOrNull { it.severity == IssueSeverity.BLOCKER }
            return Readiness(blocker == null, blocker?.message, issues)
        }
    }
}

data class RunSummary(
    val durationMs: Long, val endedBy: RunEnd, val turns: Map<String, Int>,
    val matched: Int, val offTarget: Int, val unclear: Int, val rawDataCapped: Boolean, val gapSeconds: Int,
    val gps: Boolean = false, val track: TrackSummary? = null, val gpsProblem: String? = null,
)

data class RunState(
    val phase: RunPhase, val readiness: Readiness, val demo: Boolean, val message: String, val zeroTimedOut: Boolean,
    val elapsedMs: Long, val turns: Map<String, Int>, val lastVerdict: CoachVerdict?, val zeroed: Map<String, Boolean>,
    val saveProgress: Map<String, Int?>, val banner: String?, val summary: RunSummary?,
    val connected: Map<String, Boolean>, val earbuds: Boolean,
    /** Uploading a piece of the run; recording restarts when it finishes. */
    val continuing: Boolean = false,
)

/**
 * The run lifecycle: Ready, Zeroing, Running, Saving, Done. A run is recorded in pieces: a climb or the time limit
 * ends one, and once it is saved the next begins, until Stop. Pure logic: time comes in as arguments and the boots,
 * phone and database are reached through [RunBoots] and [RunSink]. It compares dry-ski boot roll with a training
 * target and says nothing about on-snow technique.
 */
class RunController(
    private val boots: RunBoots, private val sink: RunSink, private val location: RunLocation = NoLocation,
    private val coach: () -> CoachSettings,
) {
    private var phase = RunPhase.READY
    private var demo = false
    private var message = ""
    private var zeroStartedAt = 0L
    private var zeroTimedOut = false
    private var runStartedAt = 0L
    private var endedAt = 0L
    private var savingStartedAt = 0L
    private var firstTurnAt: Long? = null
    private var lastTurnAt: Long? = null
    private var endedBy = RunEnd.MANUAL
    private var turns = mutableMapOf("L" to 0, "R" to 0)
    private var matched = 0
    private var offTarget = 0
    private var unclear = 0
    private var lastVerdict: CoachVerdict? = null
    private var modeBefore = mapOf<String, Boolean?>()
    private val changed = mutableSetOf<String>()
    private val gapStart = mutableMapOf<String, Long>()
    private val gaps = mutableListOf<RunGap>()
    private var summary: RunSummary? = null
    private var continuing = false
    private var pieceStartedAt = 0L
    private var climb = ClimbDetector()
    private var gapMs = 0L
    private var capped = false
    /** Boots that have been connected at some point in this run. */
    private val used = mutableSetOf<String>()
    private val offlineSince = mutableMapOf<String, Long>()
    private val pendingRestore = mutableSetOf<String>()
    private var gpsOn = false
    private var gpsProblem: String? = null

    /** Starts the phone's GPS if the skier wants it, and records in words why not when it will not start. */
    private fun startGps(): Boolean {
        val started = !demo && location.enabled && location.start()
        gpsProblem = when {
            demo || started -> null
            !location.enabled -> "GPS was switched off for this run"
            else -> location.problem?.let { "No GPS: $it" }
        }
        return started
    }
    private val fixes = mutableListOf<GpsFix>()

    fun readiness(forDemo: Boolean = false): Readiness {
        val issues = mutableListOf<ReadinessIssue>()
        if (!forDemo) {
            // One boot is enough: a flat battery or a fault on the other must not stop the skier recording.
            val present = SIDES.filter { boots.connected(it) }
            SIDES.filterNot { it in present }.forEach {
                issues += if (present.isEmpty()) ReadinessIssue(IssueKind.CONNECTION, "Connect your ${name(it)} boot", PreparationAction.CONNECT, it)
                else ReadinessIssue(IssueKind.CONNECTION, "The ${name(it)} boot is not connected. The run records the ${name(present.single())} boot only.",
                    PreparationAction.CONNECT, it, IssueSeverity.GUIDANCE)
            }
            present.filter { boots.flashRetained(it) }.forEach {
                issues += ReadinessIssue(IssueKind.RETAINED_DATA, "The ${name(it)} boot still holds an unsaved recording. Recover it before starting.", PreparationAction.RECOVER, it)
            }
        }
        if (!boots.earbudsReady()) issues += ReadinessIssue(IssueKind.AUDIO_ROUTE, "Connect earbuds, or allow the phone speaker in the coaching settings", PreparationAction.AUDIO)
        if (!boots.storageOk()) issues += ReadinessIssue(IssueKind.STORAGE, "Phone storage is too low to record", PreparationAction.STORAGE)
        issues += boots.preparationIssues().filter { !forDemo || it.kind in listOf(IssueKind.CAPTURE_CONFLICT, IssueKind.STORAGE) }
        return Readiness.from(issues.distinctBy { it.kind to it.side })
    }

    /** Flips both connected boots between training (false) and on-snow (true) mode. Only outside a run. */
    fun setOnSnowMode(production: Boolean) {
        if (phase != RunPhase.READY && phase != RunPhase.DONE) return
        SIDES.filter { boots.connected(it) }.forEach { boots.setProduction(it, production) }
    }

    /** Begins zeroing. Returns null if started, otherwise the reason it could not. */
    fun start(nowMs: Long, demoRun: Boolean = false): String? {
        if (phase != RunPhase.READY) return "A run is already in progress"
        val ready = readiness(demoRun)
        if (!ready.ok) return ready.reason
        demo = demoRun
        turns = mutableMapOf("L" to 0, "R" to 0)
        matched = 0; offTarget = 0; unclear = 0
        lastVerdict = null; firstTurnAt = null; lastTurnAt = null
        gaps.clear(); gapStart.clear(); changed.clear(); summary = null
        continuing = false; climb = ClimbDetector(); gapMs = 0; capped = false
        used.clear(); offlineSince.clear()
        if (!demo) used.addAll(SIDES.filter { boots.connected(it) })
        // A restore that could not be delivered after an earlier run is still owed: carry it into this run.
        changed.addAll(pendingRestore); pendingRestore.clear()
        modeBefore = SIDES.associateWith { boots.productionMode(it) }
        if (!demo) {
            for (side in used) {
                if (modeBefore[side] != true) { changed.add(side); boots.setProduction(side, true) }
                boots.zero(side)
            }
        }
        // GPS starts now, while the skier is looking at the screen: Android only grants location to a service that
        // began tracking while the app was visible, and the phone may be in a pocket by the time zeroing ends.
        fixes.clear()
        gpsOn = startGps()
        zeroStartedAt = nowMs
        zeroTimedOut = false
        phase = RunPhase.ZEROING
        message = "Stand upright. Hold still."
        return null
    }

    fun cancel() {
        if (phase != RunPhase.ZEROING) return
        restoreMode()
        location.stop(); gpsOn = false
        phase = RunPhase.READY
        message = ""
    }

    fun retryZero(nowMs: Long) {
        if (phase != RunPhase.ZEROING || !zeroTimedOut) return
        SIDES.filter { boots.connected(it) && !boots.zeroed(it) }.forEach { boots.zero(it) }
        zeroStartedAt = nowMs
        zeroTimedOut = false
        gpsOn = startGps()   // the skier is looking at the screen again
        message = "Stand upright. Hold still."
    }

    fun stop(nowMs: Long) {
        if (phase == RunPhase.RUNNING) end(nowMs, RunEnd.MANUAL)
        else if (phase == RunPhase.SAVING && continuing) {
            // Already uploading: finish that, then stop instead of recording again.
            continuing = false
            endedBy = RunEnd.MANUAL
            location.stop()
            message = "Run ended. Saving boot data"
        }
    }

    /** Stops waiting for the boots' data. The recovery carries on in the service; the modes are left as they are. */
    fun abandonSave(nowMs: Long) {
        if (phase == RunPhase.SAVING) finish(nowMs, saved = false, message = LATER_MESSAGE)
    }

    fun phase(): RunPhase = phase

    /** Delivers a mode restore that could not be sent earlier. Call when a boot reconnects. */
    fun retryRestore() {
        for (side in pendingRestore.toList()) if (boots.connected(side) && restoreConfirmed(side)) pendingRestore.remove(side)
    }

    /** Leaves the Done screen. */
    fun reset() {
        if (phase != RunPhase.DONE) return
        retryRestore()
        phase = RunPhase.READY
        message = ""
        summary = null
    }

    fun onHalfTurn(side: String, event: SkiEvent, nowMs: Long) {
        if (phase != RunPhase.RUNNING) return
        turns[side] = (turns[side] ?: 0) + 1
        if (firstTurnAt == null) firstTurnAt = nowMs
        lastTurnAt = nowMs
        sink.halfTurn(side, event, nowMs)
    }

    fun onVerdict(side: String, verdict: CoachVerdict, nowMs: Long) {
        if (phase != RunPhase.RUNNING) return
        lastVerdict = verdict
        when (verdict.verdict) {
            Verdict.POSITIVE -> matched++
            Verdict.NEGATIVE -> offTarget++
            Verdict.NONE -> unclear++
        }
        sink.verdict(side, verdict, nowMs)
    }

    /** A phone location reading. Kept only while the run is running and GPS started for it. */
    fun onFix(fix: GpsFix) {
        if (phase != RunPhase.RUNNING || !gpsOn) return
        fixes.add(fix)
        sink.fix(fix)
    }

    /** Advances the time-based transitions. Call about twice a second. */
    fun tick(nowMs: Long) {
        when (phase) {
            RunPhase.ZEROING -> when {
                demo || allConnectedZeroed() -> beginRun(nowMs)
                // One boot is enough: after the wait, a boot that cannot zero (no sensor readings) is left behind.
                nowMs - zeroStartedAt >= ZERO_TIMEOUT_MS && SIDES.any { boots.connected(it) && boots.zeroed(it) } -> beginRun(nowMs)
                !zeroTimedOut && nowMs - zeroStartedAt >= ZERO_TIMEOUT_MS -> {
                    zeroTimedOut = true
                    // A stalled zero must not leave GPS and the location indicator on for the whole lift ride.
                    location.stop(); gpsOn = false
                    val waiting = SIDES.filter { it in used && !boots.zeroed(it) }.joinToString(" and ") { name(it) }
                    message = "The $waiting boot has not zeroed. Hold still, or check it is connected."
                }
            }
            RunPhase.RUNNING -> {
                trackLinks(nowMs)
                when {
                    climbed() -> end(nowMs, RunEnd.CLIMB)
                    nowMs - pieceStartedAt >= MAX_PIECE_MS -> end(nowMs, RunEnd.LIMIT)
                }
            }
            RunPhase.SAVING -> {
                climbed()   // followed through the upload, so a descent made meanwhile re-arms it
                val offline = if (demo) emptySet() else SIDES.filterNot { boots.connected(it) }.toSet()
                offlineSince.keys.retainAll(offline)
                offline.forEach { offlineSince.putIfAbsent(it, nowMs) }
                when {
                    demo -> if (nowMs - savingStartedAt >= DEMO_SAVE_MS) saved(nowMs)
                    nowMs - savingStartedAt >= SAVE_TIMEOUT_MS -> giveUp(nowMs, LATER_MESSAGE)
                    boots.flashSaveFailed(without = offline) -> giveUp(nowMs, FAILED_MESSAGE)
                    boots.flashSaved(without = missing(nowMs)) -> saved(nowMs)
                }
            }
            else -> Unit
        }
    }

    fun state(nowMs: Long): RunState {
        val elapsed = when (phase) {
            RunPhase.RUNNING -> nowMs - runStartedAt
            RunPhase.SAVING, RunPhase.DONE -> endedAt - runStartedAt
            else -> 0L
        }
        val progress = SIDES.associateWith { side ->
            if (phase != RunPhase.SAVING) null
            else if (demo) ((nowMs - savingStartedAt) * 100 / DEMO_SAVE_MS).toInt().coerceIn(0, 100)
            else boots.saveProgress(side)
        }
        val banner = if (phase == RunPhase.RUNNING && gapStart.isNotEmpty())
            "The ${gapStart.keys.sorted().joinToString(" and ") { name(it) }} boot lost its link. Reconnecting" else null
        return RunState(phase, readiness(), demo, message, zeroTimedOut, elapsed, turns.toMap(), lastVerdict,
            SIDES.associateWith { demo || boots.zeroed(it) }, progress, banner, summary,
            SIDES.associateWith { boots.connected(it) }, boots.earbudsReady(), phase == RunPhase.SAVING && continuing)
    }

    /** Reads who is connected from the boots themselves, so every way a link can drop is noticed and timed. */
    private fun trackLinks(nowMs: Long) {
        if (demo) return
        used.addAll(SIDES.filter { boots.connected(it) })
        for (side in used) {
            if (!boots.connected(side)) gapStart.putIfAbsent(side, nowMs)
            else gapStart.remove(side)?.let { gaps.add(RunGap(side, it, nowMs)) }
        }
    }

    private fun beginRun(nowMs: Long) {
        // The boots zeroed after the timeout stopped GPS: try once more, best effort (it may be refused in a pocket).
        if (!gpsOn && zeroTimedOut && !demo && location.enabled) gpsOn = startGps()
        runStartedAt = nowMs
        val unzeroed = if (demo) emptyList() else SIDES.filter { boots.connected(it) && !boots.zeroed(it) }
        val problem = beginPiece(nowMs)
        if (problem == null) {
            unzeroed.firstOrNull()?.let {
                message = "The ${name(it)} boot did not zero, so there is no coaching from it this run. Check it has sensor readings."
            }
            return
        }
        message = problem
        location.stop(); gpsOn = false
        restoreMode()
        phase = RunPhase.READY
    }

    /** Starts recording the next piece. Returns why it could not, or null once it is running. */
    private fun beginPiece(nowMs: Long, restart: Boolean = false): String? {
        boots.beginSession(demo, restart)?.let { return it }
        val settings = coach().normalised()
        sink.started(RunStartInfo(nowMs, demo, settings.target(), settings.targetLabel(), settings.windowSize,
            settings.coachBoot.name, modeBefore, gps = gpsOn))
        pieceStartedAt = nowMs
        firstTurnAt = null; lastTurnAt = null; gaps.clear()
        continuing = false
        phase = RunPhase.RUNNING
        message = boots.coachingProblem()?.let { "Recording without coaching sounds: $it" } ?: ""
        return null
    }

    private fun allConnectedZeroed(): Boolean {
        val present = SIDES.filter { boots.connected(it) }
        used.addAll(present)
        return present.isNotEmpty() && present.all { boots.zeroed(it) }
    }

    /** Boots gone for long enough that the upload stops waiting for them. Their data stays on them. */
    private fun missing(nowMs: Long) = offlineSince.filterValues { nowMs - it >= MISSING_BOOT_MS }.keys.toSet()

    private fun climbed() = !demo && boots.altitudeM()?.let { climb.add(it) } == true

    private fun end(nowMs: Long, reason: RunEnd) {
        gapStart.toMap().forEach { (side, start) -> gaps.add(RunGap(side, start, nowMs)) }
        gapStart.clear()
        gapMs += gaps.sumOf { it.endMs - it.startMs }
        continuing = reason == RunEnd.CLIMB || reason == RunEnd.LIMIT
        boots.endSession()
        // Between pieces GPS stays on: Android would not let it start again with the phone in a pocket.
        if (!continuing) location.stop()
        endedAt = nowMs
        endedBy = reason
        savingStartedAt = nowMs
        sink.ended(RunEndInfo(nowMs, reason, firstTurnAt, lastTurnAt, gaps.toList()))
        phase = RunPhase.SAVING
        message = if (continuing) "Uploading. Recording restarts when it finishes" else "Run ended. Saving boot data"
    }

    /** A piece is safely on the phone: record the next one, or finish. */
    private fun saved(nowMs: Long) {
        capped = capped || (!demo && SIDES.any { boots.flashFull(it) })
        if (!continuing) {
            val left = missing(nowMs).filter { it in used }
            finish(nowMs, saved = true, message = if (left.isEmpty()) "" else
                "The ${left.joinToString(" and ") { name(it) }} boot was not connected, so its data was not collected. It stays on the boot; recover it when the boot is back.")
            return
        }
        if (!demo && SIDES.none { boots.connected(it) }) return   // wait for a boot to come back
        val problem = beginPiece(nowMs, restart = true) ?: return
        finish(nowMs, saved = true, message = "Recording did not restart: $problem")
    }

    private fun giveUp(nowMs: Long, why: String) = finish(nowMs, saved = false, message = why)

    private fun finish(nowMs: Long, saved: Boolean, message: String = "") {
        if (saved) restoreMode()
        if (continuing) location.stop()   // end() leaves GPS on between pieces
        continuing = false
        capped = capped || (!demo && SIDES.any { boots.flashFull(it) })
        this.message = message
        summary = RunSummary(endedAt - runStartedAt, endedBy, turns.toMap(), matched, offTarget, unclear,
            capped, (gapMs / 1000).toInt(),
            gpsOn, if (gpsOn) RunTrack.summarize(fixes) else null, if (gpsOn) null else gpsProblem)
        phase = RunPhase.DONE
    }

    /** Puts back the mode of every boot this run switched to on-snow. A command that cannot be delivered is kept and retried. */
    private fun restoreMode() {
        for (side in changed.toList()) if (restoreConfirmed(side, mustRequest = true)) changed.remove(side)
        pendingRestore.addAll(changed)
        changed.clear()
    }

    /** Queuing a command is not an acknowledgement of the boot's resulting mode. */
    private fun restoreConfirmed(side: String, mustRequest: Boolean = false): Boolean {
        if (!mustRequest && boots.productionMode(side) == false && !boots.modeChangePending(side)) return true
        val queued = boots.setProduction(side, false)
        return queued && boots.productionMode(side) == false && !boots.modeChangePending(side)
    }

    private fun name(side: String) = if (side == "L") "left" else "right"

    companion object {
        val SIDES = listOf("L", "R")
        const val ZERO_TIMEOUT_MS = 15_000L
        /** A boot holds about 26 minutes at full rate, so a piece is uploaded before then. */
        const val MAX_PIECE_MS = 25 * 60_000L
        const val DEMO_SAVE_MS = 6_000L
        const val MISSING_BOOT_MS = 60_000L
        /** Give up waiting for the boots' data after this long; the recovery carries on in the service. */
        const val SAVE_TIMEOUT_MS = 30 * 60_000L
        const val FAILED_MESSAGE = "Saving did not finish. The boots keep their data and stay in on-snow mode; open preparation and retry recovery."
        const val LATER_MESSAGE = "Saving carries on in the background. Check the logbook, then switch the boots back to Setup mode when it has finished."
    }
}
