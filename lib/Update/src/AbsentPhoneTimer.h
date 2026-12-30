#pragma once

#include <stdint.h>

namespace openski::update {
// True once on-snow mode has gone limitMs with no phone and no recording. Mode turns Wi-Fi off, so without
// this a dropped link leaves the boot unreachable until a power cycle. Safe across millis() rollover.
class AbsentPhoneTimer {
 public:
  explicit AbsentPhoneTimer(uint32_t limitMs) : limitMs_(limitMs) {}
  bool due(uint32_t nowMs, bool production, bool connected, bool recording) {
    if (!production || connected || recording) {
      counting_ = false;
      return false;
    }
    if (!counting_) {
      counting_ = true;
      sinceMs_ = nowMs;
    }
    return nowMs - sinceMs_ >= limitMs_;
  }

 private:
  uint32_t limitMs_;
  uint32_t sinceMs_ = 0;
  bool counting_ = false;
};
}  // namespace openski::update
