#include "Lsm6dsoxSensor.h"

namespace openski::imu {
namespace {
constexpr float kStandardGravity = 9.80665f;
constexpr float kDegreesToRadians = 0.01745329252f;
// ST lsm6dsox_from_fs16_to_mg / from_fs2000_to_mdps / from_lsb_to_celsius.
constexpr float kAccelMgPerLsb = 0.488f;
constexpr float kGyroMdpsPerLsb = 70.0f;
constexpr float kTemperatureLsbPerC = 256.0f;
constexpr float kTemperatureOffsetC = 25.0f;

int16_t toSignedWord(uint8_t low, uint8_t high) {  // little-endian output registers
  return static_cast<int16_t>((static_cast<uint16_t>(high) << 8) | low);
}
}  // namespace

bool Lsm6dsoxSensor::begin() {
  initialized_ = false;
  sleepMode_ = false;
  if (!bus_.restart()) return false;

  uint8_t value = 0;
  if (!bus_.readRegisters(kRegWhoAmI, &value, 1) || value != kWhoAmIValue) return false;

  // Software reset, then wait for the self-clearing SW_RESET bit.
  if (!bus_.writeRegister(kRegCtrl3C, 0x01)) return false;
  bool resetDone = false;
  for (int i = 0; i < 10 && !resetDone; ++i) {
    delayMs_(2);
    resetDone = bus_.readRegisters(kRegCtrl3C, &value, 1) && (value & 0x01) == 0;
  }
  if (!resetDone) return false;

  if (!bus_.writeRegister(kRegCtrl3C, kCtrl3Value) ||
      !bus_.writeRegister(kRegCtrl4C, kCtrl4Value) ||
      !bus_.writeRegister(kRegCtrl6C, kCtrl6Value) ||
      !bus_.writeRegister(kRegCtrl8Xl, kCtrl8Value) ||
      !bus_.writeRegister(kRegCtrl1Xl, kCtrl1Value) ||  // ODR last: outputs start once configured
      !bus_.writeRegister(kRegCtrl2G, kCtrl2Value)) {
    return false;
  }

  // Refuse to report ready if the acquisition registers did not stick.
  const struct {
    uint8_t reg;
    uint8_t expected;
  } checks[] = {
      {kRegCtrl3C, kCtrl3Value}, {kRegCtrl4C, kCtrl4Value}, {kRegCtrl6C, kCtrl6Value},
      {kRegCtrl8Xl, kCtrl8Value}, {kRegCtrl1Xl, kCtrl1Value}, {kRegCtrl2G, kCtrl2Value},
  };
  for (const auto& check : checks) {
    if (!bus_.readRegisters(check.reg, &value, 1) || value != check.expected) return false;
  }
  settleRemaining_ = kSettleSamples;
  initialized_ = true;
  return true;
}

bool Lsm6dsoxSensor::setSleepMode(bool on) {
  if (!initialized_) return false;
  if (on == sleepMode_) return true;
  // Gyro first when stopping, last when starting, so the outputs never run at a mix of old and new settings.
  const bool ok = on ? (bus_.writeRegister(kRegCtrl2G, kCtrl2SleepValue) &&
                        bus_.writeRegister(kRegCtrl6C, kCtrl6SleepValue) &&
                        bus_.writeRegister(kRegCtrl1Xl, kCtrl1SleepValue))
                     : (bus_.writeRegister(kRegCtrl6C, kCtrl6Value) &&
                        bus_.writeRegister(kRegCtrl1Xl, kCtrl1Value) &&
                        bus_.writeRegister(kRegCtrl2G, kCtrl2Value));
  if (!ok) return false;
  sleepMode_ = on;
  settleRemaining_ = on ? kSleepSettleSamples : kSettleSamples;
  return true;
}

bool Lsm6dsoxSensor::powerDown() {
  if (!initialized_) return false;
  if (!bus_.writeRegister(kRegCtrl2G, 0x00) || !bus_.writeRegister(kRegCtrl1Xl, 0x00)) return false;  // ODR = power-down
  initialized_ = false;  // begin() runs the full init again
  return true;
}

uint8_t Lsm6dsoxSensor::wakeThresholdSteps(float thresholdMps2) {
  const float mg = thresholdMps2 / kStandardGravity * 1000.0f;
  const float steps = mg / (2000.0f / 256.0f);  // +-2 g full scale is 2000 mg, over 256
  if (!(steps > 1.0f)) return 1;
  if (steps >= 63.0f) return 63;
  const uint8_t whole = static_cast<uint8_t>(steps);
  return static_cast<float>(whole) < steps ? whole + 1 : whole;
}

bool Lsm6dsoxSensor::armWakeOnMotion(float thresholdMps2, bool useInt2) {
  if (!initialized_) return false;
  // Interrupts off while the range and filters change, so no half-configured event can fire.
  if (!bus_.writeRegister(kRegTapCfg2, 0x00) || !bus_.writeRegister(kRegMd1Cfg, 0x00) ||
      !bus_.writeRegister(kRegMd2Cfg, 0x00) || !bus_.writeRegister(kRegCtrl2G, kCtrl2SleepValue) ||
      !bus_.writeRegister(kRegCtrl6C, kCtrl6SleepValue) || !bus_.writeRegister(kRegCtrl1Xl, kCtrl1WakeValue) ||
      !bus_.writeRegister(kRegWakeUpDur, kWakeUpDurValue) ||
      !bus_.writeRegister(kRegWakeUpThs, wakeThresholdSteps(thresholdMps2)) ||
      !bus_.writeRegister(kRegTapCfg0, kTapCfg0Value)) {
    return false;
  }
  delayMs_(kWakeFilterSettleMs);
  if (!bus_.writeRegister(useInt2 ? kRegMd2Cfg : kRegMd1Cfg, kRouteWakeUp) ||
      !bus_.writeRegister(kRegTapCfg2, kInterruptsEnable)) {
    return false;
  }
  sleepMode_ = true;
  return clearWakeEvent();
}

bool Lsm6dsoxSensor::clearWakeEvent() {
  uint8_t source = 0;
  return initialized_ && bus_.readRegisters(kRegWakeUpSrc, &source, 1);  // reading WAKE_UP_SRC releases the latch
}

bool Lsm6dsoxSensor::setInterruptTest(bool on, bool useInt2) {
  return initialized_ && bus_.writeRegister(useInt2 ? kRegInt2Ctrl : kRegInt1Ctrl, on ? 0x01 : 0x00);  // DRDY_XL
}

ReadResult Lsm6dsoxSensor::read(Sample& out) {
  if (!initialized_) return ReadResult::kError;
  if (sleepMode_) {  // accelerometer only: gyro and temperature are off or unread and report zero
    uint8_t status = 0;
    if (!bus_.readRegisters(kRegStatus, &status, 1)) return ReadResult::kError;
    if ((status & kStatusAccelReady) == 0) return ReadResult::kNoData;
    uint8_t data[6]{};
    if (!bus_.readRegisters(kRegOutXlA, data, sizeof(data))) return ReadResult::kError;
    if (settleRemaining_ > 0) {
      --settleRemaining_;
      return ReadResult::kNoData;
    }
    const float scale = kAccelMgPerLsb / 1000.0f * kStandardGravity;
    Sample sample{};
    sample.timestampUs = nowUs_();
    sample.accelMps2 = {toSignedWord(data[0], data[1]) * scale, toSignedWord(data[2], data[3]) * scale,
                        toSignedWord(data[4], data[5]) * scale};
    out = sample;
    return ReadResult::kSample;
  }

  uint8_t status = 0;
  if (!bus_.readRegisters(kRegStatus, &status, 1)) return ReadResult::kError;
  const uint8_t ready = kStatusAccelReady | kStatusGyroReady;
  if ((status & ready) != ready) return ReadResult::kNoData;

  uint8_t data[14]{};
  if (!bus_.readRegisters(kRegOutTempL, data, sizeof(data))) return ReadResult::kError;
  if (settleRemaining_ > 0) {  // filter turn-on transient: consume and discard
    --settleRemaining_;
    return ReadResult::kNoData;
  }

  const int16_t temperature = toSignedWord(data[0], data[1]);
  const int16_t gyroX = toSignedWord(data[2], data[3]);
  const int16_t gyroY = toSignedWord(data[4], data[5]);
  const int16_t gyroZ = toSignedWord(data[6], data[7]);
  const int16_t accelX = toSignedWord(data[8], data[9]);
  const int16_t accelY = toSignedWord(data[10], data[11]);
  const int16_t accelZ = toSignedWord(data[12], data[13]);

  Sample sample{};
  // Same near-rail diagnostic as the MPU-6050 driver (within 8 counts of full scale).
  const auto nearRail = [](int16_t v) { return v >= 32760 || v <= -32760; };
  if (nearRail(accelX) || nearRail(accelY) || nearRail(accelZ)) sample.qualityFlags |= kAccelNearRail;
  sample.timestampUs = nowUs_();
  const float accelScale = kAccelMgPerLsb / 1000.0f * kStandardGravity;
  sample.accelMps2 = {accelX * accelScale, accelY * accelScale, accelZ * accelScale};
  const float gyroScale = kGyroMdpsPerLsb / 1000.0f * kDegreesToRadians;
  sample.gyroRadps = {gyroX * gyroScale, gyroY * gyroScale, gyroZ * gyroScale};
  const auto overEncodable = [](float v) { return v >= kGyroEncodableRadps || v <= -kGyroEncodableRadps; };
  if (nearRail(gyroX) || nearRail(gyroY) || nearRail(gyroZ) || overEncodable(sample.gyroRadps.x) ||
      overEncodable(sample.gyroRadps.y) || overEncodable(sample.gyroRadps.z)) {
    sample.qualityFlags |= kGyroNearRail;
  }
  sample.temperatureC = temperature / kTemperatureLsbPerC + kTemperatureOffsetC;
  out = sample;
  return ReadResult::kSample;
}

}  // namespace openski::imu
