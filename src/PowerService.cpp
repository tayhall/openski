#include "PowerService.h"

#include <Arduino.h>
#include <stdio.h>

#include "BluetoothService.h"
#include "DozePolicy.h"
#include "ModeService.h"
#include "TrialService.h"
#include "UpdateService.h"

#if defined(CONFIG_PM_ENABLE) && defined(OPENSKI_IMU_LSM6DSOX)  // the sensor queues samples while we sleep
#define OPENSKI_CAN_DOZE 1
#include <esp_pm.h>
#endif

namespace openski::power {
namespace {
constexpr uint32_t kAwakeDelayMs = 2;
constexpr uint32_t kDozeDelayMs = 20;  // two samples wait in the sensor queue
constexpr uint32_t kMaxBenchSeconds = 600;
bool dozing = false;
bool bench = false;
uint32_t benchEndsMs = 0;
}  // namespace

void tick() {
  if (bench && static_cast<int32_t>(millis() - benchEndsMs) >= 0) bench = false;
#ifdef OPENSKI_CAN_DOZE
  const bool wanted = shouldDoze({mode::production(), bench, bluetooth::downloading(), updater::active(),
                                  trial::onTrial()});
  static bool configured = false;
  if (configured && wanted == dozing) return;
  esp_pm_config_esp32s3_t config{};
  config.max_freq_mhz = 80;
  config.min_freq_mhz = wanted ? 40 : 80;
  config.light_sleep_enable = wanted;
  if (esp_pm_configure(&config) == ESP_OK) {
    configured = true;
    dozing = wanted;
    Serial.printf("Doze %s\n", dozing ? "on" : "off");
  }
#endif
}

uint32_t loopDelayMs() { return dozing ? kDozeDelayMs : kAwakeDelayMs; }

void requestBench(uint32_t seconds) {
  bench = seconds > 0;
  benchEndsMs = millis() + 1000U * (seconds > kMaxBenchSeconds ? kMaxBenchSeconds : seconds);
}

size_t report(char* out, size_t capacity) {
  int n = snprintf(out, capacity, "dozing=%d bench=%d uptime_ms=%lu\n", dozing, bench, millis());
#ifdef OPENSKI_CAN_DOZE
  FILE* stream = fmemopen(out + n, capacity - n - 1, "w");
  if (stream != nullptr) {
    esp_pm_dump_locks(stream);
    n += ftell(stream);
    fclose(stream);
  }
#endif
  out[n] = '\0';
  return n;
}
}  // namespace openski::power
