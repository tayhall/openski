# Rolling recorder: keep recording while uploading

Status: **proposed**, awaiting approval. Built after [phone updates](2026-12-30-phone-updates-design.md).

## Why
- Nothing records during an upload. At the measured 390 records a second, a 5-minute descent takes about
  80 s and a 25-minute piece about 7 minutes (estimates from the 30 December download measurement).
- A failed upload stops recording for the rest of the run.
- One SPIFFS file holds about 26 minutes and gets slower to open and seek as it grows.

## Goals
Record from Start to Stop with no gaps; a failed or slow upload costs nothing but time. Keep every sample at
104 Hz, since turn detection is unproven and the raw data is needed. No new hardware, no partition change (so it
can be delivered as an update).

## Approaches
| Approach | Trade-off | Verdict |
|---|---|---|
| Raw ring buffer in the existing data partition | Our own flash code to test | **Chosen** |
| Several SPIFFS or LittleFS files | Less code; write stalls and slow deletes remain | Rejected |
| Stream everything live over Bluetooth | No upload wait; more radio power, data lost whenever the link drops | Rejected |

## Design
- The partition is used as a ring of 4 KB sectors, each with a header carrying a running sequence number and a
  check value, then 255 records. About 252,000 records: **40 minutes**.
- Every record has a permanent number. After a power cut the boot finds its place from the sector headers.
- The app asks for records from number N, checks and saves them, then tells the boot it may release up to N.
  Recording carries on throughout (104 records a second in, about 390 out).
- A run piece becomes a range of record numbers. Pieces still end on a climb or after 25 minutes.
- **If the buffer fills** with unsent data, the oldest is overwritten and the loss is counted and shown (my call:
  the latest skiing matters most).
- Recorder protocol version 4. The app tells the user to update a boot on an older version rather than
  supporting both.

## The risk to check first
Erasing flash pauses the processor, typically for tens of milliseconds, which would skip samples at 104 Hz. The
LSM6DSOX's own FIFO buffer covers that, and later lets the processor wake less often. A bench spike measures the
pauses and proves the FIFO before the rest is built.

## Verification
Host tests of the ring (wrap, power cut mid-sector, overwrite, release). Bench: 45 minutes continuous with
repeated uploads and forced disconnects, expecting no missing record numbers.

## Not in this design
Power tuning. Measure battery life first, using the dividers now being fitted.
