# Bench results log

Measured evidence for the [POC plan](poc-plan.md). Add a dated entry for each session; do not edit old entries.

## 2026-10-06: first bench session, loose board

**Setup.** ESP32 DevKit V1 with a GY-521 (MPU-6050) on four jumper wires, loose on a desk. Sensor 58:BF:25:9E:A6:0E, assigned as the left boot in the app. Firmware built from the repo at that point (BLE name `OpenSki-ski`) and flashed over USB on COM11 with the recorder partition layout. It reports `Recorder ready: 57662 sample slots (~576 seconds at 100 Hz)`. Phone link about −41 dBm. App with Bench tools. The board had been powered about an hour before the still capture, so that capture is a warm baseline at room temperature (sensor reading about 27 °C on the serial log).

### Resting readings
Serial log at 0.5 Hz, board resting with Y roughly pointing down, 27.0 °C:

- Acceleration about 0.62, −9.93, 1.48 m/s², total about 10.06
- Gyro about −0.034, +0.002, +0.007 rad/s (about −1.95, +0.1, +0.4 °/s)

### Six faces

Run 1 (18:38):

| Face | Total m/s² | Off axis | x | y | z |
|---|---|---|---|---|---|
| +X up | 10.319 | 1.5° | 10.315 | −0.247 | −0.110 |
| −X up | 9.281 | 1.4° | −9.278 | −0.224 | 0.042 |
| −Y up | 10.057 | 2.6° | 0.448 | −10.047 | −0.021 |
| +Y up | 9.691 | **8.1°** | 0.010 | 9.593 | −1.371 |
| +Z up | 10.109 | 2.0° | 0.228 | −0.269 | 10.103 |
| −Z up | 10.157 | 3.8° | 0.477 | 0.469 | −10.135 |

Run 2 (18:42), repeats of three faces:

| Face | Total m/s² | Off axis | x | y | z |
|---|---|---|---|---|---|
| +X up | 10.313 | 2.0° | 10.307 | −0.262 | −0.256 |
| +Y up | 9.703 | 4.1° | 0.340 | 9.678 | 0.605 |
| −Y up | 10.063 | 3.6° | 0.637 | −10.043 | 0.033 |

**Repeatability.** The same face read twice agrees to under 1 mg: +X 10.315 then 10.307 m/s²; −Y −10.047 then −10.043. Bench tool and placement are consistent.

**Best estimate** (the +Y capture in run 1 was 8° off, so Y uses run 2):

| Axis | Offset | Scale | Note |
|---|---|---|---|
| X | +0.52 m/s² (about +53 mg) | −0.10% | repeated |
| Y | −0.18 m/s² (about −18 mg) | +0.55% | placement-limited, roughly +0.1% to +0.6% |
| Z | −0.02 m/s² | **+3.2%** | one pair only, worth a repeat |

These are about the limits I recall for the MPU-6050 (offset around ±50 mg on X and Y, sensitivity ±3%), so the board looks normal. That is from memory and should be checked against the datasheet. The X offset looks like about 3° of tilt when X is horizontal, which is the size of the ±3° roll target.

### Still noise, 60 s (18:46, warm)

| Measure | Value |
|---|---|
| Gyro bias | x **−1.93**, y +0.06, z +0.38 °/s |
| Gyro noise | 0.05 °/s |
| Accelerometer noise | 0.030 m/s² |
| Effective rate | **37.9 Hz** |
| Gaps over 100 ms | 0 |

### Observations

- **Noise is not the concern.** At 0.05 °/s rms, integrating for 60 s adds under 0.05°. Bias is what matters, as the plan says.
- **Short-term bias is stable.** The serial log (about −1.95 °/s) and the 60-second BLE capture (−1.93 °/s) agree to about 0.02 °/s, inside the 0.05 °/s target. This is one temperature. The cold-start comparison is still to do.
- **The live rate is 37.9 Hz, not the documented 50 Hz.** The firmware enforces a 20 ms minimum between sends (`kLiveRateLimitMs` in `BluetoothService.cpp`) from a loop that ticks every 10 ms plus work, so sends land 20 or 30 ms apart. The flash recorder is unaffected (100 Hz). Drill timing tolerates it; a decimated true 50 Hz stream, or batching, would be better. To fix in the next firmware change.

### Not yet done

- Tilt accuracy against a reference angle (before and after applying the accelerometer correction).
- Z face repeat, and the second half of the Z pair.
- Gyro bias after a cold start and after re-warming, and the freezer test.
- Streaming health over an hour, Wi-Fi against BLE comparison, flash recording and recovery, battery run time.

## 2026-10-06 (later): complete six-face set and a clean still capture

Same board and setup, 19:37 to 19:41.

### Six faces, all six (19:41 report)

| Face | Total m/s² | Off axis (raw) | x | y | z |
|---|---|---|---|---|---|
| +X up | 10.316 | 2.4° | 10.307 | −0.228 | −0.370 |
| −X up | 9.285 | 1.4° | −9.282 | −0.227 | 0.021 |
| −Y up | 10.054 | 2.7° | 0.467 | −10.043 | 0.092 |
| +Y up | 9.695 | 2.5° | 0.209 | 9.686 | −0.360 |
| +Z up | 10.152 | 4.1° | 0.583 | −0.433 | 10.126 |
| −Z up | 10.212 | 7.3° | 1.285 | 0.192 | −10.129 |

| Axis | Offset | Scale |
|---|---|---|
| X | +0.512 m/s² | −0.12% |
| Y | −0.178 m/s² | +0.59% |
| Z | −0.002 m/s² | +3.28% |

Three sessions now agree: offsets within about 0.01 m/s² and scales within about 0.1%. These are properties of the board, not placement noise. The raw off-axis angles are inflated by the offsets: after removing them the −Z face is about 5.0° (not 7.3°) and +Z about 1.5° (not 4.1°).

### Still noise, 60 s

| Time | Gyro bias x, y, z (°/s) | Gyro noise | Accel noise | Rate | Note |
|---|---|---|---|---|---|
| 18:46 | −1.93, +0.06, +0.38 | 0.05 °/s | 0.030 m/s² | 37.9 Hz | warm baseline |
| 19:37 | −1.88, +0.09, +0.36 | 0.10 °/s | 0.215 m/s² | 37.5 Hz | **moved, disregard** |
| 19:41 | −1.94, +0.06, +0.37 | 0.05 °/s | 0.034 m/s² | 37.6 Hz | clean |

**Warm bias is stable over about an hour.** Between the two clean captures (55 minutes apart, both with the board warm at room temperature) the bias moved by 0.01 °/s on X and Z and 0.00 on Y, about 0.6° per minute, well inside the 0.05 °/s target. This says nothing yet about a cold start; that comparison is still to do. The live rate is a steady 37.5 to 37.9 Hz.

### Predicted tilt readings (before the tilt test)
From the six-face estimate, relative tilt from a flat reference should read about 0.4 to 0.8° low at 10° to 20° and about 1.8° low at 45° when tilting toward +X; tilting toward +Y stays within about 0.6°. The correction should bring these to about zero. Compare against the real tilt test.

## 2026-10-06 (20:10): first cold attempt, compromised

The board was taken out of a −25 °C freezer in a sealed bag, plugged in through the bag, and measured by hand while it warmed. The measurements were difficult through the bag and the board was handled, so **treat this attempt as unusable for conclusions**.

- The +X face reading is identical to the 19:41 capture, so it was not retaken. The X offset and scale from that report mix warm and cold.
- The other five faces were retaken with larger raw off-axis angles (4° to 8°).
- The 60 s still capture at 20:10 gave gyro bias x −2.09, y +0.27, z +0.51 °/s, gyro noise 0.14 °/s and accelerometer noise 0.125 m/s². The accelerometer noise is too large to be temperature drift, which points to handling or vibration. No board temperature was recorded, because the app does not read it and only the serial log carries `temp_c`.
- Accelerometer offsets and scales changed by no more than about 0.04 m/s² and 0.2% on the retaken faces, but given the handling this is only a weak hint.

**Repeat with the board untouched and the serial log capturing temperature**, so bias against temperature can be fitted without any hand contact. Do not attempt the six faces cold.

## Cold test: deferred

The freezer test was not completed on 6 October. The first attempt (20:10) was handled through a bag and is unusable, and a second attempt planned around a USB serial log fell through because the board was powered from a network-side supply, not the PC; by the time that was clear the board had warmed to room temperature (25.2 °C). The cold-start bias comparison, and any bias-against-temperature fit, are therefore still open.

For next time, no USB link is needed. `tools/wifi_imu_log.py` polls the board's Wi-Fi endpoint (`http://ski.local/api/v1/imu`, which includes `temperature_c`) twice a second and records gyro, accelerometer and temperature, so it works with the board powered from any charger. Start it before the board is powered; a drop in the uptime column marks the power-up. Freeze for 30 to 45 minutes in a sealed bag, power the board through the taped neck, lay it flat chip side up, and leave it untouched for about 25 minutes.

## 2026-10-06 (22:58): cold start, logged over Wi-Fi

The board was taken from the freezer in its bag, powered on, and left untouched while `tools/wifi_imu_log.py` polled it twice a second. The first reading was −4.4 °C at 25 s after power-up (the board had been out of the freezer for a short while before power-up, so it was probably about −10 °C at the start, not −25 °C), warming at roughly 10 to 15 °C a minute at first and settling near 26.9 °C within about 15 minutes. Room temperature was about 19 °C. The board stayed in its sealed bag throughout, which traps heat, and the sensor reports its own die temperature, so it settled about 8 °C above the room. A sealed enclosure on a boot would behave similarly, and the results are against the chip's own temperature, so this does not affect the comparison. The board lay tilted, about 33° off flat, which does not matter for gyro bias. About 2100 samples, uptime 25 s to 1082 s.

Gyro bias by sensor temperature (mean of single readings in each 3 °C bin):

| Temp bin (°C) | n | x (°/s) | y (°/s) | z (°/s) |
|---|---|---|---|---|
| −6 to −3 | 10 | −1.823 | +0.018 | +0.110 |
| −3 to 0 | 19 | −1.831 | +0.022 | +0.128 |
| 0 to 3 | 15 | −1.858 | −0.024 | +0.183 |
| 3 to 6 | 36 | −1.862 | −0.029 | +0.195 |
| 6 to 9 | 38 | −1.878 | −0.028 | +0.223 |
| 9 to 12 | 60 | −1.882 | −0.022 | +0.257 |
| 12 to 15 | 71 | −1.900 | −0.007 | +0.283 |
| 15 to 18 | 108 | −1.910 | +0.028 | +0.316 |
| 18 to 21 | 173 | −1.919 | +0.057 | +0.352 |
| 21 to 24 | 285 | −1.936 | +0.109 | +0.386 |
| 24 to 27 | 1279 | −1.943 | +0.187 | +0.428 |

**Fitted slope:** x −0.0040, y +0.0048, z +0.0104 °/s per °C. Between the cold bins (below 5 °C) and the warm bins (above 26 °C) the bias shifts by x −0.10, y +0.19, z +0.27 °/s.

### What it means

- **Uncompensated, the bias fails the 0.05 °/s target.** If a boot were calibrated cold and the board then warmed by about 30 °C, the worst axis (Z) would drift by roughly 0.27 °/s, about 16° of error a minute.
- **The change is smooth and close to linear in X and Z** (residuals within about 0.02 °/s), so **software temperature compensation looks viable**, using the chip's own temperature reading. Y is curved (flat below about 12 °C, then rising), so it needs a quadratic or a small table.
- **Caveats.** Temperature and time since power-up rise together, so part of this may be turn-on drift, not temperature. Y and Z at 24 to 27 °C (+0.19, +0.43) are higher than the earlier warm baseline at the same temperature (+0.06, +0.37 °/s), so there is some hysteresis or settling of about 0.1 °/s. This is a single cold run; repeatability is unknown.
- Gyro noise and the accelerometer were not assessed in this run.

## 2026-10-06 (23:22): IMU capture rate fixed, retry and build ID added

**Finding.** The board's JSON `samples` counter, divided by uptime, showed the IMU was captured at only about **83 samples/s**, not 100. The main loop ran a 10 ms delay plus work, so it caught about five of every six IMU samples. That also explains the 37.9 Hz live stream, and the flash recorder takes its samples from the same loop, so recordings were affected as well.

**Fix** (firmware, flashed over the air):

- Loop delay 10 ms to 2 ms, so every sample is caught.
- Live stream sends every second IMU sample (counted), a steady 50 Hz, instead of a 20 ms timer.
- IMU start-up retried every 2 s, with I2C bus recovery (a reset in the middle of a transfer can leave the sensor holding the data line low, which probably explains the one missed IMU after the first flash).
- A build ID (git commit, `-dirty` if uncommitted, and the date) printed at boot and served in the Wi-Fi JSON as `build`.

**Result.** After the update the board reports build `3507c23-dirty 2026-10-06` and measures **98.1 samples/s** over a 12.8 s window with no read failures (the HTTP request itself costs a few samples). The 50 Hz live rate has not yet been measured through the app; run Still 60 s in Bench tools and check the rate.

Not verified: the native firmware unit tests for the retry logic could not be run because this machine has no host C++ compiler. The logic was checked by hand against the tests.

### Cold start addendum: settling and the archived data

The raw log is in [`data/cold-start-2026-10-06.csv`](data/cold-start-2026-10-06.csv) (2888 readings, uptime 25 s to 1479 s, −4.3 to 26.8 °C), so the table above can be re-derived. The table used the first 1082 s; the file also holds the longer warm tail. At a steady 26.9 °C the bias keeps creeping slowly:

| Uptime (s) | Temp (°C) | Gyro x | Gyro y | Gyro z (°/s) |
|---|---|---|---|---|
| 600 to 800 | 26.2 | −1.944 | +0.187 | +0.427 |
| 800 to 1000 | 26.8 | −1.941 | +0.200 | +0.436 |
| 1000 to 1200 | 26.9 | −1.936 | +0.207 | +0.439 |
| 1200 to 1400 | 26.9 | −1.931 | +0.213 | +0.441 |

- **Slow settling:** about 0.02 °/s over 14 minutes at constant temperature, small next to the 0.27 °/s temperature effect but not zero. Turn-on drift is therefore part of what the temperature fit captured.
- **Hysteresis:** Y and Z settle at about +0.21 and +0.44 °/s, against the pre-freezer warm baseline of +0.06 and +0.37 at the same temperature. The thermal cycle left an offset of roughly 0.07 to 0.15 °/s. A temperature table alone will not remove that; re-calibrating at the start of each session will.

## 2026-10-07 (08:49): overnight streaming health

The board ran from the over-the-air update at 23:22 on 6 October until 08:49, about 9.5 hours, in a sealed bag on the desk, powered over USB and on Wi-Fi throughout. Read from its Wi-Fi JSON:

| Measure | Value |
|---|---|
| Samples captured | 3,401,973 |
| Average capture rate | **100.0 samples/s** (3,401,973 over about 34,000 s) |
| Read failures | **0** |
| Dropped samples | 0 (the recorder was not recording) |
| Sensor temperature | 25.96 °C (room about 19 °C; the bag traps heat) |

- **The capture-rate fix holds** over a whole night. The 98.1 samples/s measured earlier included the cost of the HTTP polling itself.
- **No I2C read failures across 3.4 million samples**, which covers the Phase 0 streaming-health check for the sensor and the Wi-Fi side.
- The `timestamp_us` field in the JSON is a 32-bit microsecond clock that wraps every 71.6 minutes (it read 3976 s after about 9.5 hours), so uptime cannot be read from it directly. The app's analysis already handles the wrap.
- Not covered: Bluetooth streaming over a long period, the flash recorder, and battery run time. This run used USB power.

## 2026-10-07 (20:13 to 20:51): ESP32-S3 tilt accuracy, X and Y

Handheld bench run of the Android Bench tools against the ESP32-S3 (MPU-6050), with a speed square as the 45° reference. Poses were set by hand, so each tilt reading includes seating error.

**Six faces** (20:13 run, saved as the per-sensor correction): offsets +0.507, −0.169, −0.005 m/s² and scales 0.9988, 1.0056, 1.0305 for x, y, z. Face magnitudes spanned 9.29 to 10.31 m/s². Off-axis error was 1.6° to 2.4° on four faces and 5.9° on −Y up and +Z up; a later +Z-up hold read 4.8° and one with the wires up read about 3.5°, so most of that looks like placement.

| Axis | Test | Raw reading | Raw error | Corrected |
|---|---|---|---|---|
| X | +Z up to −Y up | 43.3° | −1.7° | 45.4° (+0.4°) |
| X | repeat | 43.6° | −1.4° | 44.7° (−0.3°) |
| Y | +X up to +Z | 42.6° | −2.4° | not recorded |
| Y | repeat | 44.2° | −0.8° | not recorded |

- A first Y run read 52.8° (+7.8°) and was discarded as a seating error: it disagreed with both later runs by about 10°, and the known offset and scale errors explain at most a few degrees.
- Raw tilt reads about 1.5° low on both axes, so a shared correction looks plausible. The Y corrected angles were not captured, so the correction is only verified for X.
- A Z-axis run read 1.9° because the board was rotated about the vertical axis, which gravity cannot observe. It is not a Z result and was skipped. Rotation about whichever axis is vertical needs the gyro.
- Still noise (20:54:53, 60 s, 50.0 Hz, 0 gaps): gyro bias x −1.90, y +0.23, z +0.40 °/s; gyro noise 0.06 °/s; accelerometer noise 0.033 m/s². The bias matches the settled cold-start values above (x about −1.93, y +0.21, z +0.44 °/s), so it is the known turn-on bias and not new drift. Earlier exports left this section empty.

**Axes (partly measured):** with the header pins and wires pointing up, +Z reads +10.04 m/s² (x −0.36, y −0.38), so +Z is the direction the right-angle header exits the board. +X toward the mounting-hole edge is from the operator and fits an earlier x +9.37 reading; +Y is derived by the right-hand rule and not measured. The board's Wi-Fi dropped out twice during the session.

## 2026-10-08: S3 research acquisition OTA and smoke check

Flashed the `esp32-s3-supermini-research` binary to `ski-s3` at 192.168.43.28 via authenticated OTA. Before upload the board reported IMU ready, recording false and zero retained records. OTA completed successfully; the restarted API reports build `60aa7f2-dirty 2026-10-08` and profile `openski_mpu6050_research_v1`, ready true: requested 100 Hz, ±16 g, ±1000 degrees/s and nominal 20 Hz gyro bandwidth. Ready includes acquisition-register read-back checks.

A short HTTP smoke check counted 1,021 successful samples over approximately 10.165 s between request midpoints (about 100.4 Hz; request durations 0.187 s and 0.142 s, so this is an approximate rate). Read failures and near-rail counters remained zero. One >20 ms gap was already present at the first post-boot observation, maximum interval 20,039 microseconds; no additional gap appeared during the timed check. The cause of that early gap was not established.

This verifies OTA restart, profile selection and basic acquisition health only. Scale/sign, noise, dynamic filter delay, flash/BLE load, recogniser timing and synchronised skiing validation remain outstanding. The classic ESP32 was unreachable and was not flashed.

## 2026-10-17: vertical-load feasibility on a ski-mounted IMU (public data, not our hardware)

Question: is the tilt-compensated vertical acceleration in the starter calculations (row 5 of [turn metric starters](turn-metric-starters.md)) usable as a weight-on-ski measure? This is the only open ski IMU set with real downhill runs, so it was the cheapest first look. **It is not our sensor and not a boot cuff**, so it cannot confirm or rule out the idea for OpenSki; it only shows what a ski-mounted signal does.

**Data.** Beuken et al., *Distributed IMU Sensors on an Alpine Ski*, Sensors 2024, 24, 1805 (Kaggle `leopoldbeuken/distributed-imu-sensors-on-an-alpine-ski`, Apache 2.0). File `Outdoor Testing/Outdoor Testing/1_23/run10.txt`: 175 s, about 714 Hz, ten TDK ICM-42688-class IMUs on the top of one ski, accelerometer range +-16 g, easy blue run, expert or intermediate skier. The run notes say runs 7 to 10 were good data and that a quarter turn was added to the front-half sensors. Per the paper the layout is five sensors on the forebody, one under the boot and four on the aftbody; mapping the under-boot sensor to IMU 5 is my inference from the count and was not confirmed against the file.

**Method.** Orientation from VQF (6D), world-frame vertical specific force in g, zero-phase 3rd-order Butterworth low-pass. The roll-only projection from row 5 was compared with the full quaternion vertical. Turns were crudely segmented from zero crossings of the low-passed turn angle (roll, or pitch on IMU 5 because of the quarter-turn mounting), keeping segments of 0.6 to 6 s with at least 10 degrees of peak. The scripts are `tools/analysis/ski_vertical_load.py` and `tools/analysis/ski_turn_pattern_imu5.py` (need numpy, scipy and vqf). The dataset is not stored in this repo.

| Check | Result |
|---|---|
| Raw accelerometer magnitude within 15% of 1 g | 12% to 25% of samples across the ten IMUs (the earlier note reported 21% for one IMU) |
| Samples with any axis at or above 15.5 g | 0% to 2% by this count. An earlier research note reported 13% to 35% clipping under a different definition; the two were not reconciled |
| Median vertical load | 1.01 to 1.03 g on every IMU checked, so the maths is sound |
| Share below 0.25 g | Depends on the low-pass cutoff: 0 to 0.6% at 3 Hz, 0.6% to 3.7% at 6 Hz, 3.9% to 19.6% at 12 Hz; values below -2 g appear at 12 Hz on some IMUs. A fixed 0.25 g threshold has no stable meaning here |
| Roll-only projection against the full quaternion vertical (6 Hz) | correlation 0.90 to 0.99, error 0.05 to 0.13 g, with the ski's lateral axis. Both use the same orientation estimate, so this is not independent validation |
| Load at turn apex against turn transitions | IMU 0: 1.05 g against 1.04 g (apex higher in 45% of 75 segments). IMU 5, using pitch: 1.04 g against 1.02 g (48% of 77). IMU 6: 1.01 g against 1.06 g (49% of 77). The expected rise mid-turn and dip between turns was not seen |
| Position of the load minimum within a turn | median 0.37 (IMU 0), 0.40 (IMU 5), 0.58 (IMU 6); only 32% to 43% fall in the middle 30% to 70% |
| Vertical-load correlation between IMUs on the same ski (6 Hz) | 0.08 to 0.67 across the four compared (one pair negative) |

**Reading.** On a ski, the filtered vertical signal is dominated by vibration and position, not weight transfer: it does not follow the apex and transition pattern, its low-load share is set mostly by the filter, and IMUs on one rigid-looking ski disagree. This does not show a boot-cuff signal would behave the same: a ski carries far more vibration and impact than a cuff, "vertical" here is true vertical and not the slope normal, and the turn segmentation was rough (about 75 segments against roughly 25 clean left-right cycles counted earlier, so it includes chatter). Rows 6 (weightless fraction) and 12 (weight-transfer timing) therefore stay unbuilt until we have a boot-mounted two-boot recording with a load reference such as scales under each boot. The paper also says the system was built to measure ski vibration and bending, not skier load, and that its under-boot orientation estimates agreed with boot-camera footage; that supports using roll and pitch from the boot, not load.

**Not done.** Only run10 was analysed. The other nine runs in the same folder, the lab files with optical ground truth and the 4_29 and 5_17 sessions were not used.

## 27 Oct 2026: left boot noise at rest and motion wake

Left XIAO (LSM6DSOX, 192.168.43.185, on the battery) steady on the bench, 120 readings over 25 s through `/api/v1/imu`. Accelerometer standard deviation 0.0055 to 0.0069 m/s² per axis (peak to peak up to 0.043); |a| 9.957 m/s², SD 0.0053. Gyro SD 0.0004 to 0.0005 rad/s per axis (peak to peak 0.0024), resting bias about -0.001, 0.002 and -0.013 rad/s.

Sleep with motion wake (`POST /api/v1/sleep`, build d3c25e5-dirty): thresholds 0.1 m/s² on any accelerometer axis and 0.1 rad/s on any gyro axis against a 0.5 s baseline. Steady on the bench the board stayed asleep and unreachable. After about 131 s it was picked up and wiggled and woke on the accelerometer at a 0.196 m/s² change (`GET /api/v1/sleep`), then rejoined Wi-Fi. Phone reconnect and live gyro after the wake were not yet confirmed here. Battery current while asleep not yet measured.

## 30 December 2026: flash recorder and download on the left XIAO boot

Hardware: XIAO ESP32-S3 with LSM6DSOX (left boot), Pixel 9a. Uncommitted build on `feat/production-board-2`.

| Check | Before | After |
| --- | --- | --- |
| Records dropped while recording | 640 in 36 s | 0 in 77 to 92 s |
| Download of about 92 s of recording (9,361 records) | about 170 s | 24 s |
| Download of 31 s of recording (3,201 records), started automatically on stop | not measured | about 4 s |

Causes: SPIFFS was reopened for every 16-record write batch and for every download chunk; the app also carried a limit of 3 failed recorder requests over into later recordings, so a download could be skipped after earlier disconnects.

The longest gap between records was 27 ms. Downloads were measured with the phone next to the board; a 10-minute recording and both boots together have not been tried. The right boot has not received these changes.

## 2026-12-31: first phone firmware update

Board `ski-boot-1f80` (XIAO ESP32S3 + LSM6DSOX, mains powered, no cell), release build 8 (`2f8e123`) sent by the app over BLE with the phone one floor above the board. The app showed "Updated"; the board restarted and was still running 334 s later, past the 5-minute rollback limit. The app download and install over the sideloaded build also worked. Transfer time not recorded. Not tested: rollback of a bad or hanging build, a dropped link mid-transfer, a build whose code differs from what the board already ran.

## 2026-12-31: LSM6DSOX sample queue (ski-boot-1f80, over Wi-Fi)

Branch `feat/imu-fifo`, first bench run of the change, on top of 903ac07. Sample rate is the change in `sample_count` over `uptime_ms`; the board was stationary, phone connected.

| Firmware | Main loop delay | Run | Samples/s | Timestamp gaps | Longest interval |
|---|---|---|---|---|---|
| 2f8e123 (polled) | 2 ms | 60 s | 104.02 | 11 since boot (about 7 h) | 63 ms since boot |
| queued | 2 ms | 120 s | 104.04 | 0 | 10.1 ms |
| queued, first version | 150 ms (stress) | 90 s | 0 | - | - (45 sensor restarts in the window) |
| queued, fixed | 150 ms (stress) | 120 s | 104.05 | 0 | 9.9 ms |

The first version dropped one start-up sample per loop pass, so with a slow loop the ten of them outlasted the 1 s stall timeout and the sensor restarted for ever. Fixed, with a host test. Intervals of queued samples are reconstructed, so the sample count, not the interval, is the evidence that nothing was lost.

Not checked: a flash recording and a live recording in the app on this build, motion and turn detection while skiing or rolling, and an overrun longer than the queue (about 2.4 s).

## 2026-12-31: light sleep trial (throwaway branch, spare board, no sensor)

Libraries rebuilt with power management (`arduino, espidf`). Phone connected, Wi-Fi on: asleep 64% of 91 s with a 20 ms loop delay and 72% with 50 ms, no BLE drops over about 9 minutes. Current not measured. The rebuild must set `CONFIG_ESP32S3_UNIVERSAL_MAC_ADDRESSES_TWO`: the default of four moves the BLE address and the phone never reconnects.

## 2026-12-31: light sleep in the boot firmware (ski-boot-1f80, sensor fitted)

Branch `feat/doze` (tree on f6715d8). Diagnostics mode, Wi-Fi and 50 Hz live stream on, phone connected, doze forced with `GET /api/v1/power?doze_s=600`.

| State | Run | Samples/s | Gaps | BLE drops |
|---|---|---|---|---|
| awake | 60 s | 104.04 | 0 | 0 |
| dozing | 180 s | 104.03 | 0 | 0 |

Asleep 42% of the dozing period (`esp_pm` statistics). Current not measured. Not checked: on-snow mode itself (Wi-Fi off), a recording or a firmware update on this build, and behaviour over hours.

## 2027-01-01: first on-snow mode run on the sleeping build (ski-boot-1f80, Build 11)

Phone connected, production mode for about 10 minutes (switched in the app, so Wi-Fi off), then back to diagnostics.

- Asleep about 400 s: at least 55% of the on-snow period (`esp_pm` statistics; the period's exact length was not recorded).
- Bluetooth: 1 connection, 0 disconnections.
- Samples: 0 timestamp gaps, 0 stalls, 0 read failures, longest interval 12.3 ms.

Current not measured. Not checked: a recording on this build, and behaviour over hours.
