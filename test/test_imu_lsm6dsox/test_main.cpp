#include <unity.h>

#include <string.h>
#include <array>
#include <deque>
#include <vector>

#include "Lsm6dsoxSensor.h"
#include "SampleClock.h"

using namespace openski::imu;

namespace {
class FakeBus : public RegisterBus {
 public:
  uint8_t regs[256]{};
  std::vector<std::pair<uint8_t, uint8_t>> writes;
  bool restartOk = true;
  bool failWrites = false;
  bool failReads = false;
  bool ignoreWrites = false;  // writes succeed but registers do not change
  bool resetStuck = false;    // SW_RESET never self-clears
  // FIFO model: tagged 7-byte words. With `live` set, an empty FIFO refills from the output registers, so a test
  // can set values once and read them repeatedly.
  std::deque<std::array<uint8_t, 7>> fifo;
  bool live = false;
  bool overrun = false;
  uint8_t slot = 0;
  void pushWord(uint8_t tag, int16_t x, int16_t y, int16_t z, uint8_t cnt = 0xFF) {
    std::array<uint8_t, 7> w{static_cast<uint8_t>((tag << 3) | (((cnt == 0xFF ? slot : cnt) & 3) << 1))};
    const int16_t v[3] = {x, y, z};
    for (int i = 0; i < 3; ++i) {
      w[1 + 2 * i] = static_cast<uint8_t>(v[i] & 0xFF);
      w[2 + 2 * i] = static_cast<uint8_t>((v[i] >> 8) & 0xFF);
    }
    fifo.push_back(w);
  }
  void pushSet(int16_t gx, int16_t ax) {
    pushWord(0x01, gx, 0, 0);
    pushWord(0x02, ax, 0, 0);
    ++slot;
  }
  int16_t word(uint8_t lowReg) const { return static_cast<int16_t>(regs[lowReg] | (regs[lowReg + 1] << 8)); }
  void refill() {
    if (!live || !fifo.empty()) return;
    pushWord(0x01, word(0x22), word(0x24), word(0x26));
    pushWord(0x02, word(0x28), word(0x2A), word(0x2C));
    ++slot;
  }

  FakeBus() { regs[0x0F] = 0x6C; }
  bool restart() override { return restartOk; }
  bool writeRegister(uint8_t reg, uint8_t value) override {
    if (failWrites) return false;
    writes.emplace_back(reg, value);
    if (ignoreWrites) return true;
    regs[reg] = value;
    if (reg == 0x12 && (value & 0x01) && !resetStuck) regs[reg] = value & ~0x01;
    return true;
  }
  bool readRegisters(uint8_t first, uint8_t* data, size_t length) override {
    if (failReads) return false;
    if (first == 0x3A && length == 2) {
      refill();
      data[0] = static_cast<uint8_t>(fifo.size() & 0xFF);
      data[1] = static_cast<uint8_t>(((fifo.size() >> 8) & 0x03) | (overrun ? 0x40 : 0));
      return true;
    }
    if (first == 0x78 && length == 7) {
      if (fifo.empty()) {
        memset(data, 0, length);
        return true;
      }
      memcpy(data, fifo.front().data(), length);
      fifo.pop_front();
      return true;
    }
    for (size_t i = 0; i < length; ++i) data[i] = regs[(first + i) & 0xFF];
    return true;
  }
  void setWord(uint8_t lowReg, int16_t v) {
    regs[lowReg] = static_cast<uint8_t>(v & 0xFF);
    regs[lowReg + 1] = static_cast<uint8_t>((v >> 8) & 0xFF);
  }
  void setData(int16_t gx, int16_t gy, int16_t gz, int16_t ax, int16_t ay, int16_t az, int16_t t = 0) {
    setWord(0x20, t);
    setWord(0x22, gx);
    setWord(0x24, gy);
    setWord(0x26, gz);
    setWord(0x28, ax);
    setWord(0x2A, ay);
    setWord(0x2C, az);
    regs[0x1E] = 0x03;
    live = true;
    fifo.clear();
  }
  int lastWriteTo(uint8_t reg) const {
    for (auto it = writes.rbegin(); it != writes.rend(); ++it)
      if (it->first == reg) return it->second;
    return -1;
  }
};

uint32_t fakeNow = 1000;
uint32_t fakeNowUs() { return fakeNow; }
void noDelay(uint32_t) {}
}  // namespace

void setUp() { fakeNow = 1000; }
void tearDown() {}

void test_init_writes_expected_configuration() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_TRUE(s.begin());
  TEST_ASSERT_EQUAL_INT(0x46, bus.lastWriteTo(0x10));  // 104 Hz, +-16 g, LPF2
  TEST_ASSERT_EQUAL_INT(0x4C, bus.lastWriteTo(0x11));  // 104 Hz, +-2000 dps
  TEST_ASSERT_EQUAL_INT(0x44, bus.lastWriteTo(0x12));  // BDU | IF_INC (after the reset write)
  TEST_ASSERT_EQUAL_INT(0x02, bus.lastWriteTo(0x13));  // LPF1_SEL_G
  TEST_ASSERT_EQUAL_INT(0x03, bus.lastWriteTo(0x15));  // FTYPE
  TEST_ASSERT_EQUAL_INT(0x00, bus.lastWriteTo(0x17));
  TEST_ASSERT_EQUAL_UINT8(0x01, bus.writes.front().second);  // reset first
  TEST_ASSERT_EQUAL_UINT8(0x12, bus.writes.front().first);
}

void test_who_am_i_mismatch_fails_cleanly_without_writes() {
  FakeBus bus;
  bus.regs[0x0F] = 0x68;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_FALSE(s.begin());
  TEST_ASSERT_EQUAL_size_t(0, bus.writes.size());
  Sample out{};
  TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kError), static_cast<int>(s.read(out)));
}

void test_bus_restart_failure_fails_begin() {
  FakeBus bus;
  bus.restartOk = false;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_FALSE(s.begin());
}

void test_init_fails_when_reset_never_clears() {
  FakeBus bus;
  bus.resetStuck = true;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_FALSE(s.begin());
}

void test_init_fails_when_registers_do_not_stick() {
  FakeBus bus;
  bus.ignoreWrites = true;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_FALSE(s.begin());
}

void test_init_write_failure_fails_begin() {
  FakeBus bus;
  bus.failWrites = true;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_FALSE(s.begin());
}

// begin() then read and discard the filter-settling samples, so a test sees its own data first.
void beginSettled(Lsm6dsoxSensor& s, FakeBus& bus) {
  TEST_ASSERT_TRUE(s.begin());
  bus.setData(0, 0, 0, 0, 0, 0);
  Sample ignored{};
  for (int i = 0; i < Lsm6dsoxSensor::kSettleSamples; ++i) {
    TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kNoData), static_cast<int>(s.read(ignored)));
  }
}

void test_scaling_at_several_values() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  beginSettled(s, bus);
  // 2049 LSB at 0.488 mg/LSB is about 1 g; 1000 LSB * 70 mdps = 70 dps.
  bus.setData(1000, -1000, 0, 2049, -4098, 0, 256);
  fakeNow = 123456;
  Sample out{};
  TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kSample), static_cast<int>(s.read(out)));
  TEST_ASSERT_UINT32_WITHIN(9615, 123456, out.timestampUs);
  TEST_ASSERT_FLOAT_WITHIN(0.001f, 2049 * 0.000488f * 9.80665f, out.accelMps2.x);
  TEST_ASSERT_FLOAT_WITHIN(0.001f, -4098 * 0.000488f * 9.80665f, out.accelMps2.y);
  TEST_ASSERT_EQUAL_FLOAT(0.0f, out.accelMps2.z);
  TEST_ASSERT_FLOAT_WITHIN(1e-4f, 70.0f * 0.01745329252f, out.gyroRadps.x);
  TEST_ASSERT_FLOAT_WITHIN(1e-4f, -70.0f * 0.01745329252f, out.gyroRadps.y);
  TEST_ASSERT_FLOAT_WITHIN(1e-6f, 26.0f, out.temperatureC);
  TEST_ASSERT_EQUAL_UINT8(0, out.qualityFlags);
  bus.setData(10, 20, 30, 40, 50, 60, -512);
  TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kSample), static_cast<int>(s.read(out)));
  TEST_ASSERT_FLOAT_WITHIN(1e-5f, 60 * 0.000488f * 9.80665f, out.accelMps2.z);
  TEST_ASSERT_FLOAT_WITHIN(1e-5f, 30 * 0.07f * 0.01745329252f, out.gyroRadps.z);
  TEST_ASSERT_FLOAT_WITHIN(1e-5f, 23.0f, out.temperatureC);
}

void test_near_rail_flags() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  beginSettled(s, bus);
  Sample out{};
  bus.setData(0, 0, 0, 32760, 0, 0);
  s.read(out);
  TEST_ASSERT_EQUAL_UINT8(kAccelNearRail, out.qualityFlags);
  bus.setData(0, -32768, 0, 0, 0, 0);
  s.read(out);
  TEST_ASSERT_EQUAL_UINT8(kGyroNearRail, out.qualityFlags);
  bus.setData(0, 0, 32767, 0, -32760, 0);
  s.read(out);
  TEST_ASSERT_EQUAL_UINT8(kAccelNearRail | kGyroNearRail, out.qualityFlags);
  bus.setData(20000, -20000, 0, 32759, -32759, 0);  // accel one count inside the rail; gyro well inside the encodable limit
  s.read(out);
  TEST_ASSERT_EQUAL_UINT8(0, out.qualityFlags);
}

void test_no_data_until_both_halves_of_a_sample_arrive() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  beginSettled(s, bus);
  bus.live = false;
  bus.fifo.clear();
  Sample out{};
  out.timestampUs = 77;
  TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kNoData), static_cast<int>(s.read(out)));
  bus.pushWord(0x02, 100, 0, 0);  // accelerometer only
  TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kNoData), static_cast<int>(s.read(out)));
  TEST_ASSERT_EQUAL_UINT32(77, out.timestampUs);
  bus.pushWord(0x01, 100, 0, 0);  // the gyro word completes it
  TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kSample), static_cast<int>(s.read(out)));
  TEST_ASSERT_FLOAT_WITHIN(0.001f, 100 * 0.000488f * 9.80665f, out.accelMps2.x);
  TEST_ASSERT_FLOAT_WITHIN(1e-4f, 100 * 0.07f * 0.01745329252f, out.gyroRadps.x);
}

void test_init_starts_the_fifo_in_continuous_mode() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_TRUE(s.begin());
  TEST_ASSERT_EQUAL_INT(0x44, bus.lastWriteTo(0x09));  // gyro and accelerometer batched at 104 Hz
  TEST_ASSERT_EQUAL_INT(0x06, bus.lastWriteTo(0x0A));  // continuous mode
}

void test_a_backlog_is_delivered_complete_in_order_with_spaced_timestamps() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  beginSettled(s, bus);
  bus.live = false;
  bus.fifo.clear();
  for (int i = 1; i <= 6; ++i) bus.pushSet(static_cast<int16_t>(i * 10), static_cast<int16_t>(i * 100));
  fakeNow = 1000000;
  Sample out{};
  uint32_t previous = 0;
  for (int i = 1; i <= 6; ++i) {
    TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kSample), static_cast<int>(s.read(out)));
    TEST_ASSERT_FLOAT_WITHIN(0.001f, i * 100 * 0.000488f * 9.80665f, out.accelMps2.x);
    if (i > 1) TEST_ASSERT_UINT32_WITHIN(400, 9615, out.timestampUs - previous);
    previous = out.timestampUs;
  }
  TEST_ASSERT_UINT32_WITHIN(5000, 1000000 - 4807, previous);  // the newest is about half a period old
  TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kNoData), static_cast<int>(s.read(out)));
}

// A slow loop must not spread the start-up discards over ten passes: that outlasts the stall timeout and the
// sensor is restarted for ever.
void test_queued_start_up_samples_are_discarded_in_one_read() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_TRUE(s.begin());
  for (int i = 1; i <= Lsm6dsoxSensor::kSettleSamples + 2; ++i) bus.pushSet(0, static_cast<int16_t>(i * 100));
  Sample out{};
  TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kSample), static_cast<int>(s.read(out)));
  TEST_ASSERT_FLOAT_WITHIN(0.001f, (Lsm6dsoxSensor::kSettleSamples + 1) * 100 * 0.000488f * 9.80665f,
                           out.accelMps2.x);
}

// One lost or orphaned word must not pair every later accelerometer reading with the next gyro reading.
void test_an_orphaned_word_never_skews_the_pairing() {
  for (uint8_t orphan = 1; orphan <= 2; ++orphan) {  // gyro alone, then accelerometer alone
    FakeBus bus;
    Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
    beginSettled(s, bus);
    bus.live = false;
    bus.fifo.clear();
    bus.pushWord(orphan, 999, 0, 0, 0);  // its partner from time slot 0 was lost
    for (int i = 1; i <= 3; ++i) {
      bus.pushWord(0x01, static_cast<int16_t>(i * 100), 0, 0, static_cast<uint8_t>(i));
      bus.pushWord(0x02, static_cast<int16_t>(i * 100), 0, 0, static_cast<uint8_t>(i));
    }
    Sample out{};
    for (int i = 1; i <= 3; ++i) {
      TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kSample), static_cast<int>(s.read(out)));
      TEST_ASSERT_FLOAT_WITHIN(0.001f, i * 100 * 0.000488f * 9.80665f, out.accelMps2.x);
      TEST_ASSERT_FLOAT_WITHIN(1e-4f, i * 100 * 0.07f * 0.01745329252f, out.gyroRadps.x);
    }
  }
}

void test_sleeping_stops_the_fifo_and_waking_starts_it_empty() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  beginSettled(s, bus);
  TEST_ASSERT_TRUE(s.setSleepMode(true));
  TEST_ASSERT_EQUAL_INT(0x00, bus.lastWriteTo(0x0A));  // bypass
  bus.writes.clear();
  TEST_ASSERT_TRUE(s.setSleepMode(false));
  TEST_ASSERT_EQUAL_INT(0x06, bus.lastWriteTo(0x0A));
  TEST_ASSERT_TRUE(s.armWakeOnMotion(0.1f, false));
  TEST_ASSERT_EQUAL_INT(0x00, bus.lastWriteTo(0x0A));
}

void test_clock_follows_a_sensor_that_runs_fast() {
  SampleClock clock(9615);
  uint32_t now = 500000, stamp = 0, previous = 0;
  const uint32_t truePeriod = 9330;  // about 3 % faster than nominal
  for (int i = 0; i < 4000; ++i) {
    now += truePeriod;
    previous = stamp;
    stamp = clock.stamp(now, 0);
    TEST_ASSERT_TRUE(i == 0 || static_cast<int32_t>(stamp - previous) > 0);
  }
  TEST_ASSERT_UINT32_WITHIN(60, truePeriod, stamp - previous);
  TEST_ASSERT_UINT32_WITHIN(6000, now, stamp);
}

void test_clock_stays_steady_when_reads_are_bunched() {
  SampleClock clock(9615);
  uint32_t now = 500000, previous = 0;
  clock.stamp(now, 0);
  for (int batch = 0; batch < 50; ++batch) {
    now += 5 * 9615 + (batch % 2 ? 3000 : -3000);  // the loop wakes early or late
    for (int newer = 4; newer >= 0; --newer) {
      const uint32_t stamp = clock.stamp(now, static_cast<uint16_t>(newer));
      if (previous) TEST_ASSERT_UINT32_WITHIN(800, 9615, stamp - previous);
      previous = stamp;
    }
  }
}

void test_clock_jumps_forward_over_lost_samples() {
  SampleClock clock(9615);
  const uint32_t first = clock.stamp(1000000, 0);
  const uint32_t after = clock.stamp(4000000, 0);  // three seconds of samples never arrived
  TEST_ASSERT_TRUE(after - first > 2900000);
}

void test_clock_is_safe_across_a_microsecond_wrap() {
  SampleClock clock(9615);
  uint32_t now = 0xFFFFFFFFu - 20000u;
  uint32_t previous = clock.stamp(now, 0);
  for (int i = 0; i < 10; ++i) {
    now += 9615;
    const uint32_t stamp = clock.stamp(now, 0);
    TEST_ASSERT_UINT32_WITHIN(400, 9615, stamp - previous);
    previous = stamp;
  }
}

void test_read_error_leaves_output_unchanged() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_TRUE(s.begin());
  bus.setData(1, 2, 3, 4, 5, 6);
  bus.failReads = true;
  Sample out{};
  out.timestampUs = 99;
  TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kError), static_cast<int>(s.read(out)));
  TEST_ASSERT_EQUAL_UINT32(99, out.timestampUs);
}

void test_first_samples_after_start_are_discarded() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_TRUE(s.begin());
  bus.setData(1, 2, 3, 4, 5, 6);
  Sample out{};
  for (int i = 0; i < Lsm6dsoxSensor::kSettleSamples; ++i) {
    TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kNoData), static_cast<int>(s.read(out)));
  }
  TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kSample), static_cast<int>(s.read(out)));
}

void test_gyro_flagged_above_encodable_limit() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  beginSettled(s, bus);
  Sample out{};
  // 70 mdps/LSB: 26000 LSB is 1820 dps = 31.8 rad/s (encodable); 27000 LSB is 1890 dps = 33.0 rad/s, which
  // the int16 rad/s x 1000 wire format clips even though the raw value is not within 8 counts of full scale.
  bus.setData(26000, 0, 0, 0, 0, 0);
  s.read(out);
  TEST_ASSERT_EQUAL_UINT8(0, out.qualityFlags);
  bus.setData(0, 27000, 0, 0, 0, 0);
  s.read(out);
  TEST_ASSERT_EQUAL_UINT8(kGyroNearRail, out.qualityFlags);
  bus.setData(0, 0, -27000, 0, 0, 0);
  s.read(out);
  TEST_ASSERT_EQUAL_UINT8(kGyroNearRail, out.qualityFlags);
}

void test_sleep_mode_is_accelerometer_only_and_low_power() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_FALSE(s.setSleepMode(true));  // not initialised yet
  TEST_ASSERT_TRUE(s.begin());
  bus.regs[0x1E] = 0x03;
  Sample out{};
  for (int i = 0; i < 12; ++i) s.read(out);  // clear the start-up discards
  bus.writes.clear();
  TEST_ASSERT_TRUE(s.setSleepMode(true));
  TEST_ASSERT_EQUAL_INT(0x00, bus.lastWriteTo(0x11));  // gyro power-down
  TEST_ASSERT_EQUAL_INT(0x13, bus.lastWriteTo(0x15));  // low-power accelerometer
  TEST_ASSERT_EQUAL_INT(0x26, bus.lastWriteTo(0x10));  // 26 Hz, +-16 g, LPF2
  TEST_ASSERT_EQUAL_UINT8(0x11, bus.writes.front().first);  // gyro stopped first
  // Only the accelerometer needs to be ready; the gyro never is. The first outputs are discarded.
  bus.setData(1000, 2000, 3000, 2048, 0, -2048);
  bus.regs[0x1E] = 0x01;
  for (int i = 0; i < 4; ++i) TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kNoData), static_cast<int>(s.read(out)));
  TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kSample), static_cast<int>(s.read(out)));
  TEST_ASSERT_FLOAT_WITHIN(0.01f, 2048 * 0.488f / 1000.0f * 9.80665f, out.accelMps2.x);
  TEST_ASSERT_FLOAT_WITHIN(0.01f, -2048 * 0.488f / 1000.0f * 9.80665f, out.accelMps2.z);
  TEST_ASSERT_EQUAL_FLOAT(0.0f, out.gyroRadps.x);  // gyro is off: reads as zero, not the stale register
  // Back to full rate: the gyro starts last and the filters settle again.
  bus.writes.clear();
  TEST_ASSERT_TRUE(s.setSleepMode(false));
  TEST_ASSERT_EQUAL_INT(0x46, bus.lastWriteTo(0x10));
  TEST_ASSERT_EQUAL_INT(0x4C, bus.lastWriteTo(0x11));
  TEST_ASSERT_EQUAL_INT(0x03, bus.lastWriteTo(0x15));
  TEST_ASSERT_EQUAL_UINT8(0x11, bus.writes.back().first);
}

void test_begin_leaves_sleep_mode() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_TRUE(s.begin());
  TEST_ASSERT_TRUE(s.setSleepMode(true));
  TEST_ASSERT_TRUE(s.begin());
  bus.setData(1000, 2000, 3000, 100, 200, 300);
  Sample out{};
  for (int i = 0; i < 11; ++i) s.read(out);
  TEST_ASSERT_TRUE(out.gyroRadps.x != 0.0f);  // normal acquisition again, gyro read
}

void test_power_down_stops_both_sensors_until_begin() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_FALSE(s.powerDown());  // not initialised yet
  TEST_ASSERT_TRUE(s.begin());
  bus.writes.clear();
  TEST_ASSERT_TRUE(s.powerDown());
  TEST_ASSERT_EQUAL_INT(0x00, bus.lastWriteTo(0x10));  // accelerometer power-down
  TEST_ASSERT_EQUAL_INT(0x00, bus.lastWriteTo(0x11));  // gyro power-down
  Sample out{};
  TEST_ASSERT_EQUAL(static_cast<int>(ReadResult::kError), static_cast<int>(s.read(out)));
  TEST_ASSERT_TRUE(s.begin());  // full start-up again
  TEST_ASSERT_EQUAL_INT(0x46, bus.lastWriteTo(0x10));
}

void test_wake_threshold_steps_round_up_and_clamp() {
  TEST_ASSERT_EQUAL_UINT8(1, Lsm6dsoxSensor::wakeThresholdSteps(0.0f));
  TEST_ASSERT_EQUAL_UINT8(1, Lsm6dsoxSensor::wakeThresholdSteps(0.05f));   // below one step
  TEST_ASSERT_EQUAL_UINT8(2, Lsm6dsoxSensor::wakeThresholdSteps(0.1f));    // 10.2 mg is 1.3 steps of 7.8125 mg
  TEST_ASSERT_EQUAL_UINT8(4, Lsm6dsoxSensor::wakeThresholdSteps(0.3f));    // 30.6 mg is 3.9 steps
  TEST_ASSERT_EQUAL_UINT8(63, Lsm6dsoxSensor::wakeThresholdSteps(50.0f));  // beyond the 6-bit field
}

void test_arm_wake_on_motion_configures_the_wake_up_detector() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_FALSE(s.armWakeOnMotion(0.1f, false));  // not initialised yet
  TEST_ASSERT_TRUE(s.begin());
  bus.writes.clear();
  TEST_ASSERT_TRUE(s.armWakeOnMotion(0.1f, false));
  TEST_ASSERT_EQUAL_INT(0x00, bus.lastWriteTo(0x11));  // gyro off
  TEST_ASSERT_EQUAL_INT(0x13, bus.lastWriteTo(0x15));  // low-power accelerometer
  TEST_ASSERT_EQUAL_INT(0x12, bus.lastWriteTo(0x10));  // 12.5 Hz, +-2 g, LPF2
  TEST_ASSERT_EQUAL_INT(0x10, bus.lastWriteTo(0x5C));  // WAKE_THS_W = full scale / 256
  TEST_ASSERT_EQUAL_INT(2, bus.lastWriteTo(0x5B));     // two steps
  TEST_ASSERT_EQUAL_INT(0x01, bus.lastWriteTo(0x56));  // latched, slope filter
  TEST_ASSERT_EQUAL_INT(0x20, bus.lastWriteTo(0x5E));  // wake-up on INT1
  TEST_ASSERT_EQUAL_INT(0x00, bus.lastWriteTo(0x5F));  // not on INT2
  TEST_ASSERT_EQUAL_INT(0x80, bus.lastWriteTo(0x58));  // interrupts enabled
  // The interrupts are switched off first and enabled last, after the filters had time to settle.
  TEST_ASSERT_EQUAL_UINT8(0x58, bus.writes.front().first);
  TEST_ASSERT_EQUAL_UINT8(0x00, bus.writes.front().second);
  TEST_ASSERT_EQUAL_UINT8(0x58, bus.writes.back().first);
}

void test_arm_wake_on_motion_can_route_to_int2() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_TRUE(s.begin());
  TEST_ASSERT_TRUE(s.armWakeOnMotion(0.1f, true));
  TEST_ASSERT_EQUAL_INT(0x20, bus.lastWriteTo(0x5F));
  TEST_ASSERT_EQUAL_INT(0x00, bus.lastWriteTo(0x5E));
}

void test_arm_fails_cleanly_on_write_error_and_begin_restores_normal_acquisition() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_TRUE(s.begin());
  bus.failWrites = true;
  TEST_ASSERT_FALSE(s.armWakeOnMotion(0.1f, false));
  bus.failWrites = false;
  TEST_ASSERT_TRUE(s.armWakeOnMotion(0.1f, false));
  TEST_ASSERT_TRUE(s.begin());  // full reset and the normal configuration again
  TEST_ASSERT_EQUAL_INT(0x46, bus.lastWriteTo(0x10));
  TEST_ASSERT_EQUAL_INT(0x4C, bus.lastWriteTo(0x11));
}

void test_clear_wake_event_reads_the_source_register() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_FALSE(s.clearWakeEvent());  // not initialised
  TEST_ASSERT_TRUE(s.begin());
  TEST_ASSERT_TRUE(s.clearWakeEvent());
  bus.failReads = true;
  TEST_ASSERT_FALSE(s.clearWakeEvent());
}

void test_interrupt_test_drives_int2() {
  FakeBus bus;
  Lsm6dsoxSensor s(bus, fakeNowUs, noDelay);
  TEST_ASSERT_FALSE(s.setInterruptTest(true, true));  // not started
  TEST_ASSERT_TRUE(s.begin());
  TEST_ASSERT_TRUE(s.setInterruptTest(true, true));
  TEST_ASSERT_EQUAL_INT(0x01, bus.lastWriteTo(0x0E));  // INT2_CTRL: accelerometer data ready
  TEST_ASSERT_TRUE(s.setInterruptTest(false, true));
  TEST_ASSERT_EQUAL_INT(0x00, bus.lastWriteTo(0x0E));
  TEST_ASSERT_TRUE(s.setInterruptTest(true, false));
  TEST_ASSERT_EQUAL_INT(0x01, bus.lastWriteTo(0x0D));  // INT1_CTRL
}

int main(int, char**) {
  UNITY_BEGIN();
  RUN_TEST(test_wake_threshold_steps_round_up_and_clamp);
  RUN_TEST(test_arm_wake_on_motion_configures_the_wake_up_detector);
  RUN_TEST(test_arm_wake_on_motion_can_route_to_int2);
  RUN_TEST(test_arm_fails_cleanly_on_write_error_and_begin_restores_normal_acquisition);
  RUN_TEST(test_clear_wake_event_reads_the_source_register);
  RUN_TEST(test_power_down_stops_both_sensors_until_begin);
  RUN_TEST(test_init_writes_expected_configuration);
  RUN_TEST(test_who_am_i_mismatch_fails_cleanly_without_writes);
  RUN_TEST(test_bus_restart_failure_fails_begin);
  RUN_TEST(test_init_fails_when_reset_never_clears);
  RUN_TEST(test_init_fails_when_registers_do_not_stick);
  RUN_TEST(test_init_write_failure_fails_begin);
  RUN_TEST(test_scaling_at_several_values);
  RUN_TEST(test_near_rail_flags);
  RUN_TEST(test_no_data_until_both_halves_of_a_sample_arrive);
  RUN_TEST(test_init_starts_the_fifo_in_continuous_mode);
  RUN_TEST(test_a_backlog_is_delivered_complete_in_order_with_spaced_timestamps);
  RUN_TEST(test_queued_start_up_samples_are_discarded_in_one_read);
  RUN_TEST(test_an_orphaned_word_never_skews_the_pairing);
  RUN_TEST(test_sleeping_stops_the_fifo_and_waking_starts_it_empty);
  RUN_TEST(test_clock_follows_a_sensor_that_runs_fast);
  RUN_TEST(test_clock_stays_steady_when_reads_are_bunched);
  RUN_TEST(test_clock_jumps_forward_over_lost_samples);
  RUN_TEST(test_clock_is_safe_across_a_microsecond_wrap);
  RUN_TEST(test_first_samples_after_start_are_discarded);
  RUN_TEST(test_gyro_flagged_above_encodable_limit);
  RUN_TEST(test_read_error_leaves_output_unchanged);
  RUN_TEST(test_sleep_mode_is_accelerometer_only_and_low_power);
  RUN_TEST(test_begin_leaves_sleep_mode);
  RUN_TEST(test_interrupt_test_drives_int2);
  return UNITY_END();
}
