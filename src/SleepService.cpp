#include "SleepService.h"

#include <Arduino.h>
#include <driver/rtc_io.h>
#include <esp_attr.h>
#include <esp_sleep.h>
#include <esp_system.h>
#include <esp_task_wdt.h>

#include "AppConfig.h"
#include "BatteryMath.h"
#include "BatteryService.h"
#include "BluetoothService.h"
#include "ImuService.h"
#include "RecorderService.h"
#include "StillnessTimer.h"
#include "TrialService.h"
#include "UpdateService.h"
#include "WakeDetector.h"
#include "WifiService.h"

namespace openski::sleep {
namespace {
constexpr unsigned long kSettleBeforeSleepMs = 1000;  // lets the HTTP reply or BLE response go out first
constexpr uint64_t kPollIntervalUs = 100000;          // wake-up check period; the worst-case wake latency
// With the IMU in its 26 Hz accelerometer-only mode the baseline is taken quickly, then the board only checks
// every 2 s: a pick-up changes the tilt for as long as the boot is held, so it is still caught, at most 2 s late.
constexpr uint64_t kBaselinePollIntervalUs = 200000;
constexpr uint64_t kWatchPollIntervalUs = 2000000;
constexpr unsigned long kSensorSilentMs = 10000;  // no new IMU sample for this long while asleep: restart
constexpr uint32_t kRecordMagic = 0x4f534c50;         // "OSLP"

struct Record {
  uint32_t magic;
  uint32_t sleptMs;
  float triggerDelta;
  uint8_t gyroTrigger;
  uint8_t armFailure;  // why this was a light sleep and not a deep one
};
RTC_NOINIT_ATTR Record record;  // survives esp_restart(); undefined after a power cycle, hence the magic

// Low-cell deep sleep: the board wakes on a timer, reads the cell and goes straight back to sleep unless it
// is charged enough to run. RTC memory survives deep sleep, so the cell voltage that caused the shutdown
// is still there for the report after the wake.
constexpr uint64_t kLowBatteryWakeIntervalUs = 10ULL * 60ULL * 1000000ULL;
constexpr uint32_t kLowBatteryMagic = 0x4f4c4f57;  // "OLOW"
struct LowBatteryRecord {
  uint32_t magic;
  float shutdownVolts;
};
RTC_NOINIT_ATTR LowBatteryRecord lowBatteryRecord;

// Movement sleep by deep sleep, for builds with the IMU interrupt wired (config::kImuInterruptPin). The IMU's
// own wake-up detector raises the pin, which wakes the ESP32 (ext1, any high) and restarts it. A long timer wake
// is the dead-man check: with nothing polling the IMU, a sensor that has failed would otherwise leave the board
// asleep with its radios off. On a timer wake the board checks the IMU answers, re-arms and sleeps again
// without starting the radios; if the IMU is gone it boots normally so the fault is visible.
constexpr uint64_t kMotionDeadManIntervalUs = 30ULL * 60ULL * 1000000ULL;
constexpr uint32_t kMotionMagic = 0x4f4d4f54;  // "OMOT"
// The IMU's wake-up detector responds to a change between successive 12.5 Hz samples. At 0.1 m/s^2 (the light-sleep
// polling threshold) a desk shaken by footsteps woke the boot at once, and every false wake costs a full boot
// plus the idle period with the radios on, so the deep sleep uses a coarser threshold (rounded up to whole steps).
constexpr float kDeepSleepWakeThresholdMps2 = 0.5f;
constexpr int kPinSettleTries = 10;            // a boot still moving, or a stuck pin, holds the line high
constexpr unsigned long kPinSettleStepMs = 500;
RTC_NOINIT_ATTR uint32_t motionMagic;

LastWake last;

// The pin number only if the wire is really there. One firmware runs on units with and without it, and a unit
// without it must not deep sleep: nothing would wake it when picked up. The IMU drives the pin and it is read
// back; a missing wire leaves it at the pull-down level. Unknown (IMU not ready yet) counts as not wired.
int interruptPin() {
  static int result = -2;  // -2: not determined yet
  if (result != -2) return result;
  if (config::kImuInterruptPin < 0) return result = -1;
  if (!imu::setInterruptTest(true, config::kImuInterruptUsesInt2)) return -1;  // try again later
  pinMode(config::kImuInterruptPin, INPUT_PULLDOWN);
  delay(30);  // a few samples at 104 Hz
  const bool wired = digitalRead(config::kImuInterruptPin) == HIGH;
  imu::setInterruptTest(false, config::kImuInterruptUsesInt2);
  Serial.println(wired ? "IMU interrupt wired: movement sleep is a deep sleep"
                       : "IMU interrupt not wired: no deep sleep on this unit");
  return result = wired ? config::kImuInterruptPin : -1;
}

// Arms the IMU and deep-sleeps. Never returns on success (the IMU wakes the board with a restart). Returning
// at all means it could not be done: the reason is in last.armFailure and the IMU is left in an undefined
// state, so the caller must restore it with imu::begin().
void deepSleepOnMotion() {
  if (interruptPin() < 0) {
    last.armFailure = ArmFailure::kNoInterruptPin;
    return;
  }
  if (!imu::armWakeOnMotion(kDeepSleepWakeThresholdMps2, config::kImuInterruptUsesInt2)) {
    last.armFailure = ArmFailure::kArmRejected;
    return;
  }
  const gpio_num_t pin = static_cast<gpio_num_t>(config::kImuInterruptPin);
  pinMode(pin, INPUT_PULLDOWN);
  bool low = false;
  for (int i = 0; i < kPinSettleTries && !low; ++i) {
    low = digitalRead(pin) == LOW;
    if (!low) {
      imu::clearWakeEvent();
      delay(kPinSettleStepMs);
    }
  }
  if (!low) {
    last.armFailure = ArmFailure::kPinStuckHigh;
    return;
  }
  motionMagic = kMotionMagic;
  esp_sleep_enable_ext1_wakeup(1ULL << pin, ESP_EXT1_WAKEUP_ANY_HIGH);
  esp_sleep_enable_timer_wakeup(kMotionDeadManIntervalUs);
  rtc_gpio_pullup_dis(pin);
  rtc_gpio_pulldown_en(pin);  // a missing wire must not read as movement
  Serial.flush();
  battery::dividerOff();  // switched on again by battery::begin() on the next wake
  esp_deep_sleep_start();
}

[[noreturn]] void deepSleepLowBattery();

// The low-cell shutdown, for a timer wake of the movement sleep that finds the cell flat.
[[noreturn]] void lowBatteryShutdown(float volts) {
  imu::powerDown();
  lowBatteryRecord.magic = kLowBatteryMagic;
  lowBatteryRecord.shutdownVolts = volts;
  deepSleepLowBattery();
}

[[noreturn]] void deepSleepLowBattery() {
  Serial.flush();
  battery::dividerOff();  // switched on again by battery::begin() on the next wake
  esp_sleep_enable_timer_wakeup(kLowBatteryWakeIntervalUs);
  esp_deep_sleep_start();
}

// A boot with the IMU interrupt wired puts itself to sleep once it has lain still this long, so a boot left on
// a bench or in a bag does not run its radios flat. Builds without the pin never sleep on their own.
#ifndef OPENSKI_IDLE_SLEEP_MS
#define OPENSKI_IDLE_SLEEP_MS (10UL * 60UL * 1000UL)
#endif
constexpr uint32_t kIdleSleepMs = OPENSKI_IDLE_SLEEP_MS;
// Looser than the wake threshold (0.1 m/s^2): footsteps or a passing lorry shaking the table must not keep the
// boot awake, while real handling (a pick-up is several m/s^2) still restarts the period.
constexpr float kIdleAccelThresholdMps2 = 0.5f;

bool requested = false;
unsigned long requestedAtMs = 0;
motion::StillnessTimer stillness(kIdleSleepMs, kIdleAccelThresholdMps2);
uint32_t stillnessSamples = 0;

// Feeds new IMU samples to the stillness timer and asks for sleep when the period is up. Recording or a flash
// download restarts the period, so sleep never starts straight after one ends.
void autoSleepTick() {
  const uint32_t now = millis();
  if (requested || recorder::status().recording || bluetooth::downloading() || trial::onTrial() ||
      updater::active()) {
    stillness.restart(now);
    return;
  }
  const imu::Stats& stats = imu::monitor().stats();
  if (stats.ready && imu::monitor().hasSample() && stats.samples != stillnessSamples) {
    stillnessSamples = stats.samples;
    const imu::Sample& s = imu::monitor().latest();
    stillness.update(now, s.accelMps2.x, s.accelMps2.y, s.accelMps2.z, s.gyroRadps.x, s.gyroRadps.y,
                     s.gyroRadps.z);
  }
  if (stillness.idle(now) && request() == Result::kOk) Serial.println("Still for the idle period: sleeping");
}
}  // namespace

float wakeThresholdMps2() {
  return interruptPin() >= 0 ? kDeepSleepWakeThresholdMps2 : motion::WakeDetector::kAccelThresholdMps2;
}
uint32_t stillForMs() { return stillness.stillMs(millis()); }
uint32_t autoSleepMs() { return interruptPin() >= 0 ? kIdleSleepMs : 0; }

Result request() {
  if (requested) return Result::kAlready;
  if (recorder::status().recording) return Result::kRecording;
  if (bluetooth::downloading()) return Result::kRecording;  // a flash download is under way: not now
  if (trial::onTrial() || updater::active()) return Result::kRecording;  // a wake is a reset: it would roll back
  if (!imu::monitor().stats().ready) return Result::kNoSensor;  // nothing could wake it
  requested = true;
  requestedAtMs = millis();
  Serial.println("Sleep requested");
  return Result::kOk;
}

const char* armFailureName(ArmFailure failure) {
  switch (failure) {
    case ArmFailure::kNoInterruptPin: return "no_interrupt_pin";
    case ArmFailure::kImuNotReady: return "imu_not_ready";
    case ArmFailure::kArmRejected: return "arm_rejected";
    case ArmFailure::kPinStuckHigh: return "pin_stuck_high";
    case ArmFailure::kNone: break;
  }
  return "none";
}

bool pending() { return requested; }
LastWake lastWake() { return last; }

void begin() {
  stillness.restart(millis());
  if (esp_reset_reason() == ESP_RST_SW && record.magic == kRecordMagic) {
    last.wokeFromSleep = true;
    last.gyroTrigger = record.gyroTrigger != 0;
    last.triggerDelta = record.triggerDelta;
    last.sleptMs = record.sleptMs;
    last.armFailure = static_cast<ArmFailure>(record.armFailure);
    Serial.printf("Woke from sleep after %lu ms: %s moved %.3f %s\n", static_cast<unsigned long>(last.sleptMs),
                  last.gyroTrigger ? "gyro" : "accelerometer", last.triggerDelta,
                  last.gyroTrigger ? "rad/s" : "m/s^2");
  }
  record.magic = 0;  // a later reset that is not a wake must not look like one
}

void motionWakeCheck() {
  // Read the pin before the wiring check below drives it.
  const bool pinWasHigh = config::kImuInterruptPin >= 0 && digitalRead(config::kImuInterruptPin) == HIGH;
  interruptPin();
  if (esp_reset_reason() != ESP_RST_DEEPSLEEP || motionMagic != kMotionMagic) return;
  const esp_sleep_wakeup_cause_t cause = esp_sleep_get_wakeup_cause();
  const bool deadManCheck = cause == ESP_SLEEP_WAKEUP_TIMER;
  last.wakeCause = static_cast<int>(cause);
  last.imuPinHigh = pinWasHigh;
  motionMagic = 0;
  if (deadManCheck) {
    const battery::Reading cell = battery::reading();
    if (cell.valid && battery::lowCellAtRest(cell.volts)) {
      Serial.printf("Sleep check: cell at %.3f V: low-battery deep sleep, plug in to charge\n", cell.volts);
      lowBatteryShutdown(cell.volts);
    }
    if (imu::monitor().stats().ready) {
      Serial.println("Sleep check: IMU answers, back to sleep");
      deepSleepOnMotion();  // returns only if it could not re-arm: boot normally below
    } else {
      last.armFailure = ArmFailure::kImuNotReady;
    }
    Serial.printf("Sleep check: IMU not responding or not re-armed (%s), booting normally\n", armFailureName(last.armFailure));
    return;
  }
  last.wokeFromSleep = true;  // the IMU raised its interrupt; the size of the movement and the time slept are not kept
  last.gyroTrigger = false;
  last.triggerDelta = 0.0f;
  last.sleptMs = 0;
  Serial.println("Woke from sleep: the IMU detected movement");
}

void lowBatteryCheck() {
  if (esp_reset_reason() != ESP_RST_DEEPSLEEP || lowBatteryRecord.magic != kLowBatteryMagic) return;
  const battery::Reading cell = battery::reading();
  if (cell.valid && !battery::resumeFromShutdown(cell.volts)) {
    Serial.printf("Cell still low (%.3f V, resume at %.2f V): back to deep sleep\n", cell.volts,
                  battery::kResumeAtVolts);
    deepSleepLowBattery();
  }
  last.wokeFromLowBattery = true;
  last.lowBatteryVolts = lowBatteryRecord.shutdownVolts;
  lowBatteryRecord.magic = 0;
  Serial.printf("Woke from low-battery shutdown (shut down at %.3f V, now %.3f V)\n", last.lowBatteryVolts,
                cell.volts);
}

void tick() {
  if (battery::lowCellShutdownDue()) {
    const float volts = battery::reading().volts;
    Serial.printf("Cell at %.3f V: low-battery deep sleep, plug in to charge\n", volts);
    if (recorder::status().recording) recorder::stop();  // keeps what was recorded in flash
    bluetooth::stop();
    wifi::setEnabled(false);
    lowBatteryShutdown(volts);  // nothing can wake the board but the timer, so the IMU is powered down
  }
  if (interruptPin() >= 0) autoSleepTick();
  if (!requested || millis() - requestedAtMs < kSettleBeforeSleepMs) return;
  if (recorder::status().recording || bluetooth::downloading() || !imu::monitor().stats().ready) {  // changed in the settling second
    requested = false;
    return;
  }

  Serial.println("Going to sleep: BLE and Wi-Fi off, waiting for movement");
  Serial.flush();
  bluetooth::stop();
  wifi::setEnabled(false);

  deepSleepOnMotion();  // never returns on success: the IMU wakes the board with a restart
  if (interruptPin() >= 0) {
    Serial.println("Wake-on-motion could not be armed: light sleep instead");
    imu::begin();  // restores normal acquisition after the failed arm
    if (!imu::monitor().stats().ready) {
      Serial.println("IMU not responding: restarting");
      Serial.flush();
      esp_restart();  // nothing could wake it, and the radios are off: the normal boot brings everything back
    }
  }

  // Nothing else may run while asleep: the loop is the sleep loop until the wake restart.
  const unsigned long startedMs = millis();
  motion::WakeDetector detector;
  uint32_t lastSamples = imu::monitor().stats().samples;
  const bool lowPower = imu::setSleepMode(true);
  Serial.println(lowPower ? "IMU in low-power accelerometer-only mode" : "IMU sleep mode unavailable: full rate");
  esp_sleep_enable_timer_wakeup(lowPower ? kBaselinePollIntervalUs : kPollIntervalUs);
  bool slowPolling = false;
  unsigned long lastNewSampleMs = millis();
  for (;;) {
    esp_task_wdt_reset();  // asleep on purpose: this loop is not the main loop the watchdog is waiting for
    esp_light_sleep_start();
    // Take everything waiting: at full rate (no low-power mode) the sensor queues samples while we sleep.
    for (int i = 0; i < 512; ++i) {
      const uint32_t before = imu::monitor().stats().samples;
      imu::pollQuiet();
      if (imu::monitor().stats().samples == before) break;
    }
    const imu::Stats& stats = imu::monitor().stats();
    if (!imu::monitor().hasSample() || stats.samples == lastSamples) {
      if (millis() - lastNewSampleMs > kSensorSilentMs) {
        Serial.println("IMU silent while asleep: restarting");
        Serial.flush();
        esp_restart();  // not recorded as a wake; the normal boot brings the radios and the sensor back
      }
      continue;
    }
    lastSamples = stats.samples;
    lastNewSampleMs = millis();
    if (lowPower && !slowPolling && detector.armed()) {
      slowPolling = true;
      esp_sleep_enable_timer_wakeup(kWatchPollIntervalUs);
    }
    const imu::Sample& s = imu::monitor().latest();
    if (!detector.update(s.accelMps2.x, s.accelMps2.y, s.accelMps2.z, s.gyroRadps.x, s.gyroRadps.y,
                         s.gyroRadps.z)) {
      continue;
    }
    record.magic = kRecordMagic;
    record.armFailure = static_cast<uint8_t>(last.armFailure);
    record.sleptMs = millis() - startedMs;
    record.triggerDelta = detector.triggerDelta();
    record.gyroTrigger = detector.triggeredByGyro() ? 1 : 0;
    esp_restart();
  }
}
}  // namespace openski::sleep
