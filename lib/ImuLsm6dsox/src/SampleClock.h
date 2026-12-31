#pragma once

#include <stdint.h>

namespace openski::imu {

// Timestamps for samples that waited in the sensor's FIFO. Each sample is one period after the last, nudged
// toward what the host clock says it should be, so stamps stay evenly spaced when the loop reads late or in
// bursts and still follow a sensor whose real rate is a few percent off nominal. Unsigned arithmetic
// throughout: safe across a micros() wrap.
class SampleClock {
 public:
  explicit SampleClock(uint32_t nominalPeriodUs) : nominalUs_(nominalPeriodUs) { reset(); }

  void reset() {
    periodUs_ = static_cast<float>(nominalUs_);
    started_ = false;
  }

  // The stamp for the oldest waiting sample, with `newer` samples still queued behind it at time nowUs.
  uint32_t stamp(uint32_t nowUs, uint16_t newer) {
    const uint32_t period = static_cast<uint32_t>(periodUs_ + 0.5f);
    const uint32_t expected = nowUs - newer * period - period / 2;  // the newest is half a period old on average
    if (!started_) {
      started_ = true;
      return last_ = expected;
    }
    const uint32_t next = last_ + period;
    const int32_t error = static_cast<int32_t>(expected - next);
    if (error > kResyncUs) return last_ = expected;  // samples were lost: show the gap
    if (error < -kResyncUs) return last_ += period / 2;  // never step backwards
    periodUs_ += static_cast<float>(error) / 1024.0f;  // critically damped with the 1/16 below
    const float limit = static_cast<float>(nominalUs_) * 0.08f;
    if (periodUs_ > nominalUs_ + limit) periodUs_ = nominalUs_ + limit;
    if (periodUs_ < nominalUs_ - limit) periodUs_ = nominalUs_ - limit;
    return last_ = next + error / 16;
  }

 private:
  static constexpr int32_t kResyncUs = 50000;
  uint32_t nominalUs_;
  float periodUs_ = 0;
  uint32_t last_ = 0;
  bool started_ = false;
};

}  // namespace openski::imu
