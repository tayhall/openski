#include <Arduino.h>

#include "Breadcrumb.h"
#include "Diagnostics.h"
#include "BatteryService.h"
#include "BluetoothService.h"
#include "ImuService.h"
#include "MagService.h"
#include "ModeService.h"
#include "MotionService.h"
#include "OtaService.h"
#include "PowerService.h"
#include "RecorderService.h"
#include "SecretStore.h"
#include "SleepService.h"
#include "TelemetryService.h"
#include "TrialService.h"
#include "UpdateService.h"
#include "WifiService.h"

void setup() {
#ifdef OPENSKI_LOW_POWER_RADIO
  setCpuFrequencyMhz(80);  // Lower supply current for small cells; still ample for the 100 Hz loop.
#endif
  openski::secrets::begin();  // before anything that reads Wi-Fi or OTA settings
  openski::diagnostics::begin();
  openski::breadcrumb::recover();
  openski::trial::begin();
  openski::sleep::begin();
  openski::battery::begin();  // before the radio starts, so the first reading is not under Wi-Fi load
  openski::sleep::lowBatteryCheck();  // after a low-cell deep sleep, goes back to sleep unless charged
  openski::recorder::begin();
  openski::imu::begin();
  openski::sleep::motionWakeCheck();  // after a movement deep sleep: report the wake, or re-sleep on the timer check
  openski::magnetometer::begin();  // after the IMU, which starts the shared I2C bus
  openski::wifi::begin();
  openski::telemetry::begin();
#ifdef OPENSKI_LOW_POWER_RADIO
  if (openski::battery::brownoutBoot()) {
    Serial.println("Safe boot after brownout: BLE off, Wi-Fi only at reduced power");
  } else {
    openski::bluetooth::begin();
  }
#else
  openski::bluetooth::begin();
#endif
  openski::breadcrumb::watch();
}

void loop() {
  namespace crumb = openski::breadcrumb;
  crumb::feed(openski::updater::active());
  // Samples queue in the sensor while the loop is away, so each one goes through every consumer in turn.
  constexpr int kMaxSamplesPerLoop = 32;  // bounded so a long backlog cannot starve the radios
  for (int taken = 0; taken < kMaxSamplesPerLoop; ++taken) {
    crumb::at("imu", taken);
    const bool fresh = openski::imu::tick();
    crumb::at("motion", taken);
    openski::motion::tick();
    crumb::at("record", taken);
    openski::recorder::tick(openski::imu::monitor());
    crumb::at("live", taken);
    openski::bluetooth::sampleTick();
    if (!fresh) break;
  }
  crumb::at("magnetometer");
  openski::magnetometer::tick();
  crumb::at("wifi");
  openski::wifi::tick();
  crumb::at("ota");
  openski::ota::tick();
  crumb::at("telemetry");
  openski::telemetry::tick();
  crumb::at("bluetooth");
  openski::bluetooth::tick();
  crumb::at("mode");
  openski::mode::tick();
  crumb::at("updater");
  openski::updater::tick();
  crumb::at("diagnostics");
  openski::diagnostics::tick();
  crumb::at("battery");
  openski::battery::tick();
  crumb::at("sleep");
  openski::sleep::tick();  // blocks while asleep
  crumb::at("power");
  openski::power::tick();
  // Awake: 2 ms, which the polled MPU-6050 needs to catch every 100 Hz sample. Dozing: longer, so the chip can
  // light sleep while the LSM6DSOX queues samples.
  crumb::at("delay");
  delay(openski::power::loopDelayMs());
}
