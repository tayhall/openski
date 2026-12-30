# Design: upload each piece of a ski session on the lift

Status: approved 30 December 2026.

## Drills

Drills keep their own ending: finishing a drill stops the recording and uploads it. The climb and 25-minute triggers and the automatic restart apply to "Start a run" only.

## Why

Skiing for an hour or two with the phone in a pocket. One boot holds about 26 minutes of full-rate data, so the recording has to be split and uploaded during the day, without the skier touching the phone.

## Behaviour

1. Start is pressed once.
2. The boots record at full rate.
3. An upload starts at the first of: **Stop is pressed**; the phone has climbed 20 m; the recording reaches 25 minutes.
4. After a climb or time-limit upload, recording restarts by itself once the data is validated on the phone and erased from the board. After Stop it does not restart, and the upload finishes what is left.
5. The climb trigger is re-armed only after the skier has started going down.

## Approaches

| Approach | Trade-off |
|---|---|
| **Split on climb, time limit or Stop (chosen)** | Uses the existing download; nothing is recorded while uploading. |
| 1-minute pieces, uploaded while recording | No blind time; needs new firmware and protocol, and reading while writing may cause gaps. |
| One long recording, uploaded at the end | Does not fit in the storage set up today. |

## Calls made here

- Climb is measured with the phone's barometer; GPS altitude only if the phone has no barometer.
- 20 m is a starting figure, to tune on snow.
- A rest no longer ends a recording (replaces the 20 seconds without a turn in "Start a run").
- The logbook keeps one session per recorded piece.
- With two boots, recording restarts once both have been uploaded and erased.

## Limits

- Nothing is recorded while uploading: about 6 to 7 minutes for one boot after a full 25 minutes, estimated from a 24 s download of 92 s of recording. Two boots are untested.
- A failed upload keeps the data on the board and does not restart recording over it.
- Climb detection can be tested with synthetic height data; it needs a real lift to prove it. Battery life is unmeasured.

## One boot (added 30 December 2026)

One connected boot is enough to start a run. A boot that disappears is waited for 60 s at upload time, then the run carries on without it; its data stays on it and is recovered when it returns.
