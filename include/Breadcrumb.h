#pragma once

// Where the main loop is, kept in RTC memory so it survives a watchdog or crash restart. The last fault is copied
// to flash, so a later power cycle does not lose it; /api/v1/status reports it.
#include <Arduino.h>
#include <Preferences.h>
#include <esp_system.h>
#include <esp_task_wdt.h>
#include <string.h>

namespace openski::breadcrumb {
struct Mark {
  uint32_t magic;
  char stage[20];
  uint32_t detail;
};
struct Fault {
  int reason;  // esp_reset_reason_t: 4 crash, 5 or 6 watchdog; 0 none recorded
  char stage[20];
  uint32_t detail;
};
inline constexpr uint32_t kMagic = 0x42524431;
inline constexpr uint32_t kIdleLimitS = 180;    // an erase of a full recording can take minutes
inline constexpr uint32_t kUpdateLimitS = 20;   // nothing in a firmware transfer takes this long

inline Mark& current() {
  static RTC_NOINIT_ATTR Mark mark;
  return mark;
}
inline Fault& lastFault() {
  static Fault fault{};
  return fault;
}
inline void at(const char* stage, uint32_t detail = 0) {
  Mark& mark = current();
  strlcpy(mark.stage, stage, sizeof(mark.stage));
  mark.detail = detail;
  mark.magic = kMagic;
}

// Call first in setup(): records what the previous run was doing if it ended badly.
inline void recover() {
  const int reason = static_cast<int>(esp_reset_reason());
  const bool bad = reason == ESP_RST_PANIC || reason == ESP_RST_INT_WDT || reason == ESP_RST_TASK_WDT ||
                   reason == ESP_RST_WDT;
  Preferences store;
  if (!store.begin("openski-crumb", false)) return;
  if (bad && current().magic == kMagic) {
    Fault fault{};
    fault.reason = reason;
    strlcpy(fault.stage, current().stage, sizeof(fault.stage));
    fault.detail = current().detail;
    store.putBytes("fault", &fault, sizeof(fault));
  }
  if (store.getBytesLength("fault") == sizeof(Fault)) store.getBytes("fault", &lastFault(), sizeof(Fault));
  store.end();
  current().magic = 0;
}

// Restarts the boot if the loop stops: call at the end of setup(), then feed() every loop.
inline void watch() {
  esp_task_wdt_init(kIdleLimitS, true);
  esp_task_wdt_add(nullptr);
}
inline void feed(bool updating) {
  static bool tight = false;
  if (updating != tight) {
    tight = updating;
    esp_task_wdt_init(updating ? kUpdateLimitS : kIdleLimitS, true);
  }
  esp_task_wdt_reset();
}
}  // namespace openski::breadcrumb
