# Run upload on the lift: implementation plan

**Goal:** A run records until a climb, 25 minutes or Stop, uploads, and restarts itself (not after Stop).

**Spec:** `docs/superpowers/specs/2026-12-30-run-upload-on-lift-design.md`

**Architecture:** `RunController` stays a pure state machine; one run is now a series of pieces, each its own session. The service supplies phone altitude. Drills are unchanged.

## Global constraints

- Climb 20 m; re-armed after 10 m of descent; piece limit 25 minutes; barometer, else GPS altitude.
- A failed upload never restarts recording over the data.
- GPS stays on between pieces (Android will not restart it from a pocket).

## Review focus

1. Upload fails or times out: the run ends, recording does not restart.
2. Stop pressed during an automatic upload: finishes without restarting.
3. Still riding the lift when recording restarts: no second upload.
4. No boot connected when the upload finishes: wait, do not end the run.
5. Coaching cannot restart (earbuds gone): the run ends with the reason.

## Task 1: climb detector and segmented runs (`RunController.kt`, `RunControllerTest.kt`)

- `class ClimbDetector { fun add(altitudeM: Double): Boolean }` — true once per climb.
- `RunBoots.altitudeM(): Double? = null`; `RunEnd` gains `CLIMB`, `LIMIT`; `RunState.continuing: Boolean`.
- `MAX_PIECE_MS = 25 * 60_000L`; the quiet and first-turn limits are removed.
- Tests first: climb, limit, restart, no double trigger, Stop during upload, failure, no boot, restart refused, quiet no longer ends.

## Task 2: service and screen (`SensorSessionService.kt`, `RunActivity.kt`)

- Barometer registered from run start to run end; 5 s mean. No barometer: 30 s mean of GPS altitude.
- Saving screen offers "Stop run" while the run will restart.

## Task 3: verify and document

`:app:assembleDebug :app:testDebugUnitTest :app:lintDebug`, install, update `docs/android-acceptance.md`.
