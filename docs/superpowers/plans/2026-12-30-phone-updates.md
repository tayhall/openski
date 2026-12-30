# Phone Updates Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build app and firmware in GitHub Actions and install both from the phone, with no PC.

**Architecture:** A workflow publishes a release holding the APK, one signed firmware image for both boots and a manifest. The app downloads them and streams firmware over a new BLE characteristic pair; the boot verifies the signature, switches app slot, and rolls back unless the app confirms the new image.

**Tech Stack:** Arduino-ESP32 (`Update.h`, `Preferences`, mbedtls, `esp_ota_ops`), NimBLE 1.4, native Kotlin, GitHub Actions, openssl.

**Spec:** `docs/superpowers/specs/2026-12-30-phone-updates-design.md`

## Global Constraints

- Released binaries contain no Wi-Fi or OTA password; CI never creates `include/wifi_config.h`.
- Signature: ECDSA P-256, DER (at most 72 bytes), over SHA-256 of `target` + one zero byte + build number (u32 LE) + image. A build number below the confirmed one is refused (`kOldBuild=9`); CI passes the workflow run number as `OPENSKI_BUILD_NUMBER`, PC builds are 0.
- Update refused while recording, while unsent data is held, or with a valid cell reading below 3.6 V.
- A BLE-installed image not confirmed within 5 minutes rolls back. PC (USB, ArduinoOTA) installs are never on trial.
- On-snow mode, not recording, no phone for 5 minutes: back to diagnostics.
- One firmware for both boots: environment and target `xiao-boot`. Which foot a unit is on is chosen in the app. Release repository: `tayhall/openski`. No new Android dependencies.
- No GitHub secret is created without the user's OK at that moment (Task 8).

## Review Focus

1. Bluetooth drops mid-transfer: old firmware keeps running, a new `begin` starts cleanly (Tasks 2, 5).
2. An image signed for other hardware (a different target name): refused as a bad signature (Task 2).
3. User power-cycles during the trial: old firmware returns and the app says so, not "updated" (Tasks 5, 6).
4. A PC upload after this change does not silently roll back 5 minutes later (Task 4).
5. No signal at the hill: an already downloaded release can still be sent to a boot (Task 7).

---

### Task 0: One firmware for both boots

**Files:** Modify `platformio.ini`, `lib/Imu/src/Imu.h`, `lib/Imu/src/ImuMonitor.h`, `lib/ImuLsm6dsox/src/Lsm6dsoxSensor.h`, `src/SleepService.cpp`, `test/test_imu_lsm6dsox`, `CLAUDE.md`, `docs/garden-trial-protocol.md`, `docs/project-status.md`, `docs/poc-plan.md`.

**Produces:** environments `xiao-boot` and `xiao-boot-ota` (hostname `ski-boot-xxxx` from the MAC) replacing the `xiao-left-mag`, `xiao-right` and plain XIAO environments; `bool ImuSensor::setInterruptTest(bool on, bool useInt2)`.

- [ ] One environment: magnetometer support (a missing chip is already tolerated), battery on GPIO2, interrupt on GPIO4 from INT2.
- [ ] A unit without the interrupt wire must not deep sleep (it could never wake on movement). Test `interrupt_test_drives_int2`: the driver routes data-ready to INT2 and restores it. At start, drive it and read GPIO4; if it never goes high, treat the pin as absent (light sleep, as today).
- [ ] Host tests pass; `pio run -e xiao-boot` succeeds. Flash both boards from the PC; check sensor, battery and, on each, sleep and wake. Commit.

---

### Task 1: Leave on-snow mode when the phone is gone

**Files:** Create `lib/Update/src/AbsentPhoneTimer.h`, `test/test_update/test_main.cpp`; modify `src/ModeService.cpp`, `src/main.cpp`, `include/ModeService.h`.

**Produces:** `openski::update::AbsentPhoneTimer{uint32_t limitMs}` with `bool due(uint32_t nowMs, bool production, bool connected, bool recording)`; `openski::mode::tick()`.

- [ ] Test `absent_phone_reverts_after_limit`: false at 299999 ms, true at 300000 ms; a connection, recording or diagnostics mode restarts the count; correct across `millis()` rollover.
- [ ] Run `.venv/Scripts/pio.exe test -e native -f test_update`: FAIL (no header). Needs the WinLibs `mingw64/bin` on PATH.
- [ ] Implement; `mode::tick()` calls `set(Mode::kDiagnostics)` when due, limit 300000. Call it from `loop()` after `bluetooth::tick()`.
- [ ] Test passes; `pio run -e xiao-boot` succeeds. Commit.

### Task 2: Transfer state machine and signature check

**Files:** Create `lib/Update/src/UpdateSession.h`, `UpdateFrames.h`; extend `test/test_update/test_main.cpp`; create `tools/sign_firmware.sh`.

**Produces:**
- `enum class Result : uint8_t {kOk=0, kRecording=1, kDataHeld=2, kLowBattery=3, kBadSize=4, kBadOffset=5, kBadSignature=6, kFlashError=7, kInvalid=8}`
- `struct Sink { virtual bool begin(uint32_t size)=0; virtual bool write(const uint8_t*, size_t)=0; virtual bool verify(const uint8_t* sig, size_t len)=0; virtual bool commit()=0; virtual void abort()=0; };`
- `class UpdateSession { explicit UpdateSession(Sink&); Result begin(uint32_t size, const uint8_t* sig, size_t sigLen, bool recording, bool dataHeld, float cellVolts, bool cellValid); Result data(uint32_t offset, const uint8_t*, size_t); Result end(); void abort(); uint32_t received() const; bool active() const; };`
- Control writes, little endian: `01 size:u32 build:u32 sigLen:u8 sig`, `02` end, `03` abort, `04` confirm. Data write: `offset:u32 bytes`. Notify: `[opcode|0x80 (data ack: 0x90), result:u8, received:u32]`.

- [ ] Tests with a fake sink: refusals in the order recording, data held, low battery (3.59 refused, 3.60 and an invalid reading accepted); size 0 or above 0x200000 is `kBadSize`; signature length 0 or above 72 is `kInvalid`; a gap returns `kBadOffset` with `received()` unchanged; a repeated block is ignored as `kOk`; bytes past size are `kBadSize`; `end()` early is `kBadSize`; failed `verify` returns `kBadSignature`, calls `abort`, never `commit`; `begin` after `abort` starts at 0.
- [ ] Run, FAIL; implement; run, PASS.
- [ ] `tools/sign_firmware.sh <target> <build> <image> <key.pem> <out.sig>`: pipes `target\0` + image into `openssl dgst -sha256 -sign`. Check: sign with a throwaway key, `openssl dgst -sha256 -verify` says `Verified OK`, and fails with the other target name. Commit.

### Task 3: Passwords in board storage

**Files:** Create `include/SecretStore.h`, `src/SecretStore.cpp`; modify every user of `config::kWifiSsid`, `kWifiPassword`, `kOtaPassword` (grep), `src/main.cpp`.

**Produces:** `openski::secrets::begin()`, `const char* wifiSsid()`, `wifiPassword()`, `otaPassword()`.

- [ ] `begin()` uses `Preferences` namespace `openski`: a non-empty compiled value overwrites the stored one, an empty one reads it. Call before `wifi::begin()`.
- [ ] Build with `wifi_config.h` moved aside; `grep -c` of the SSID and both passwords in `firmware.bin` is 0 (read the values from the moved file, print only counts). Restore the file, even if the step fails.
- [ ] Build normally. Commit.

### Task 4: Target name and rollback

**Files:** Modify `platformio.ini` (`-DOPENSKI_TARGET=\"xiao-boot\"`), `include/AppConfig.h` (`kTarget`, default `"unknown"`), extend `lib/Update`; create `include/TrialService.h`, `src/TrialService.cpp`, `include/update_key.example.h`.

**Produces:** `openski::trial::begin()`, `tick()`, `bool onTrial()`, `bool confirm()`, `markInstalledByBle()`; pure `TrialAction trialAction(bool pendingVerify, bool bleFlag)` returning `kNone, kMarkValid, kHoldTrial, kClearFlag`.

- [ ] Test: `(true,false)→kMarkValid`, `(true,true)→kHoldTrial`, `(false,true)→kClearFlag`, `(false,false)→kNone`. Run, FAIL; implement; PASS.
- [ ] Define `extern "C" bool verifyRollbackLater() { return true; }` (without `extern "C"` it is silently ignored). On trial, `tick()` calls `esp_ota_mark_app_invalid_rollback_and_reboot()` at 300000 ms; `confirm()` marks valid and clears the flag.
- [ ] `sleep::request()` and auto sleep are refused while on trial (a sleep wake is a reset, which would roll back).
- [ ] On confirm, store the build number as the minimum (NVS `minbuild`); the minimum in force is the larger of it and the running build.
- [ ] `xiao-boot` builds. Commit.

### Task 5: Boot side Bluetooth update

**Files:** Create `include/UpdateService.h`, `src/UpdateService.cpp`, `include/update_key.h` (public key only, committed); modify `src/BluetoothService.cpp`, `docs/ble-protocol.md`.

**Consumes:** Tasks 2 to 4.
**Produces:** control `b1e7a100-3c31-4d59-a2c8-1e9f2f810007` (read, write, notify), data `...810008` (write without response). Read returns `version=1, onTrial:u8, received:u32`, then `target\0build\0`.

- [ ] `Sink` over `Update.h`, hashing `kTarget\0` + bytes with mbedtls as they arrive; `verify` uses `mbedtls_pk_verify` against `update_key.h`; `commit` is `Update.end(true)`.
- [ ] BLE callbacks only copy into a FreeRTOS queue (32 blocks); the loop task writes flash. Acknowledge every 16 blocks, on the last block and on a gap (at most one gap notice per 500 ms).
- [ ] Disconnect calls `abort()`. `end` success: notify, `markInstalledByBle()`, restart after 1 s. `04` calls `trial::confirm()`, `kInvalid` when not on trial.
- [ ] The key pair is generated at this step only after the Task 8 OK; until then `update_key.h` holds a bench key.
- [ ] Document both characteristics in `docs/ble-protocol.md`. Builds succeed. Commit.

### Task 6: App side transfer

**Files:** Create `UpdateProtocol.kt`, `FirmwareSender.kt` (in `android/app/src/main/java/com/openski/android/`), `UpdateProtocolTest.kt`, `FirmwareSenderTest.kt`; modify `BleSensorClient.kt`, `SensorSessionService.kt`.

**Produces:** `object UpdateProtocol { fun begin(size:Int, sig:ByteArray):ByteArray; fun end():ByteArray; fun confirm():ByteArray; fun block(offset:Int, image:ByteArray, max:Int):ByteArray; fun decodeAck(b:ByteArray):UpdateAck?; fun decodeInfo(b:ByteArray):BootInfo? }`; `BootInfo(target, build, onTrial, received)`; `class FirmwareSender(image, sig, blockSize, transport)` with `start()`, `onAck(ack)`, `progress: Int`, `state: SendState {IDLE, SENDING, REBOOTING, DONE, FAILED}`, `error: String?`.

- [ ] Tests: frames byte for byte; window of 16 blocks then waits; `kBadOffset` rewinds to the ack's `received`; refusal codes map to plain sentences ("Recover the recording on this boot first", "Charge the boot"); 20 rewinds without progress fails; after reboot, info with the new build and `onTrial` gives confirm then DONE; info with the old build gives FAILED "The boot went back to the previous version".
- [ ] Run `.\gradlew.bat :app:testDebugUnitTest`, FAIL; implement; PASS.
- [ ] Wire into the client (data writes `WRITE_TYPE_NO_RESPONSE`, high priority held) and the service (`updateBlocker(side): String?`, refused during a run, drill, recording or recovery; 30 s without an ack fails). Confirm only after a live sample arrives. Build and lint. Commit.

### Task 7: Releases in the app

**Files:** Create `ReleaseClient.kt`, `UpdatesActivity.kt`, `ReleaseClientTest.kt`; modify `AndroidManifest.xml`, `HomeActivity.kt` (Boots tab), `docs/android-acceptance.md`.

**Produces:** manifest JSON `{"build":"<short sha> <date>","apk":{"file","sha256"},"firmware":[{"target","file","size","sha256","build_number":0,"signature":"<base64>"}]}`; `ReleaseClient.latest(): Release?`, `download(release)`, `stored(): Release?`.

- [ ] Tests with a fake fetcher: newest release with a `manifest.json` wins (prereleases included); a SHA-256 mismatch is discarded; a failed fetch leaves the stored release usable.
- [ ] Implement, FAIL then PASS. Files go to `filesDir/release/`, replaced only once complete and verified.
- [ ] `UpdatesActivity` (`Snow` look): each boot's build and target, the available build, "Download", "Update" for each connected boot with progress and `error`, and "Get app update" opening the APK URL in the browser. Image chosen by `BootInfo.target`; no match means no button.
- [ ] Build, unit tests, lint; add the hardware checks to the acceptance doc. Commit.

### Task 8: Release workflow

**Files:** Create `.github/workflows/release.yml`; modify `platformio.ini`, `android/app/build.gradle.kts`, `CLAUDE.md`.

- [ ] Pin `platform = espressif32@<version>` to what `.venv/Scripts/pio.exe pkg list -e xiao-right` shows.
- [ ] `versionCode = System.getenv("OPENSKI_VERSION_CODE")?.toInt() ?: 1`; the workflow passes the run number. A later PC install needs `adb install -r -d`.
- [ ] **Ask the user** before `gh secret set DEBUG_KEYSTORE_B64` (from `~/.android/debug.keystore`) and `FIRMWARE_SIGNING_KEY`. Generate the real key outside the repository, keep a backup the user chooses, put its public half in `update_key.h`.
- [ ] Workflow on push to `main`, `feat/**`, `claude/**`, and `workflow_dispatch`: unit, native and fixture tests; APK; the `xiao-boot` build; sign; write the manifest; publish release `build-<run>` (prerelease off `main`).
- [ ] Push; the run succeeds; `apksigner verify --print-certs` on the released APK shows the local debug certificate; passwords count 0 in the released image. Commit.

### Task 9: Bench proof, one board at a time with USB to hand

- [ ] Flash each board once from the PC (stores passwords, installs the public key).
- [ ] From the phone: good update; Bluetooth off mid-transfer; wrong signature; image signed for another target name; a deliberately crashing image (rolls back); no confirm (rolls back after 5 minutes); PC upload stays after 6 minutes.
- [ ] Record results and transfer time in `docs/bench-results.md`. Commit.
