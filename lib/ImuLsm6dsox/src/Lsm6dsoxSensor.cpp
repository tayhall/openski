#include "Lsm6dsoxSensor.h"

#include <string.h>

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

void Lsm6dsoxSensor::restartFifoState() {
  haveGyro_ = haveAccel_ = false;
  clock_.reset();
}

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
      !bus_.writeRegister(kRegCtrl2G, kCtrl2Value) ||
      !bus_.writeRegister(kRegFifoCtrl3, kFifoCtrl3Value) ||
      !bus_.writeRegister(kRegFifoCtrl4, kFifoContinuous)) {
    return false;
  }

  // Refuse to report ready if the acquisition registers did not stick.
  const struct {
    uint8_t reg;
    uint8_t expected;
  } checks[] = {
      {kRegCtrl3C, kCtrl3Value}, {kRegCtrl4C, kCtrl4Value}, {kRegCtrl6C, kCtrl6Value},
      {kRegCtrl8Xl, kCtrl8Value}, {kRegCtrl1Xl, kCtrl1Value}, {kRegCtrl2G, kCtrl2Value},
      {kRegFifoCtrl3, kFifoCtrl3Value}, {kRegFifoCtrl4, kFifoContinuous},
  };
  for (const auto& check : checks) {
    if (!bus_.readRegisters(check.reg, &value, 1) || value != check.expected) return false;
  }
  settleRemaining_ = kSettleSamples;
  restartFifoState();
  initialized_ = true;
  return true;
}

bool Lsm6dsoxSensor::setSleepMode(bool on) {
  if (!initialized_) return false;
  if (on == sleepMode_) return true;
  // Gyro first when stopping, last when starting, so the outputs never run at a mix of old and new settings.
  const bool ok = on ? (bus_.writeRegister(kRegCtrl2G, kCtrl2SleepValue) &&
                        bus_.writeRegister(kRegCtrl6C, kCtrl6SleepValue) &&
                        bus_.writeRegister(kRegCtrl1Xl, kCtrl1SleepValue) &&
                        bus_.writeRegister(kRegFifoCtrl4, kFifoBypass))
                     : (bus_.writeRegister(kRegFifoCtrl4, kFifoContinuous) &&
                        bus_.writeRegister(kRegCtrl6C, kCtrl6Value) &&
                        bus_.writeRegister(kRegCtrl1Xl, kCtrl1Value) &&
                        bus_.writeRegister(kRegCtrl2G, kCtrl2Value));
  if (!ok) return false;
  sleepMode_ = on;
  settleRemaining_ = on ? kSleepSettleSamples : kSettleSamples;
  if (!on) restartFifoState();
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
      !bus_.writeRegister(kRegMd2Cfg, 0x00) || !bus_.writeRegister(kRegFifoCtrl4, kFifoBypass) ||
      !bus_.writeRegister(kRegCtrl2G, kCtrl2SleepValue) ||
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

  uint8_t status[2]{};
  if (!bus_.readRegisters(kRegFifoStatus1, status, sizeof(status))) return ReadResult::kError;
  uint16_t level = static_cast<uint16_t>(status[0] | ((status[1] & 0x03) << 8));

  // Take words until one usable sample (gyro and accelerometer) is complete; the rest stay queued for the next
  // call. Start-up samples (filter turn-on transient) are dropped here, all those waiting at once.
  bool complete = false;
  while (level > 0 && !complete) {
    uint8_t word[7]{};
    if (!bus_.readRegisters(kRegFifoDataOutTag, word, sizeof(word))) {
      haveGyro_ = haveAccel_ = false;
      return ReadResult::kError;
    }
    --level;
    const uint8_t tag = word[0] >> 3;
    // The chip numbers each time slot (2 bits). Only words of one slot make a sample: a half left over from a
    // lost word (I2C error, overflow, start-up) is dropped instead of shifting every later pair by one.
    const uint8_t slot = (word[0] >> 1) & 0x03;
    if (tag == kTagGyro) {
      memcpy(gyroWord_, word + 1, sizeof(gyroWord_));
      haveGyro_ = true;
      gyroSlot_ = slot;
      if (haveAccel_ && accelSlot_ != slot) haveAccel_ = false;
    } else if (tag == kTagAccel) {
      memcpy(accelWord_, word + 1, sizeof(accelWord_));
      haveAccel_ = true;
      accelSlot_ = slot;
      if (haveGyro_ && gyroSlot_ != slot) haveGyro_ = false;
    }
    if (!(haveGyro_ && haveAccel_)) continue;
    haveGyro_ = haveAccel_ = false;
    if (settleRemaining_ > 0) {
      --settleRemaining_;
    } else {
      complete = true;
    }
  }
  if (!complete) return ReadResult::kNoData;

  const uint16_t newer = level / 2;
  if (newer == 0) {  // caught up: refresh the slowly changing temperature
    uint8_t raw[2]{};
    if (!bus_.readRegisters(kRegOutTempL, raw, sizeof(raw))) return ReadResult::kError;
    temperatureC_ = toSignedWord(raw[0], raw[1]) / kTemperatureLsbPerC + kTemperatureOffsetC;
  }
  const int16_t gyroX = toSignedWord(gyroWord_[0], gyroWord_[1]);
  const int16_t gyroY = toSignedWord(gyroWord_[2], gyroWord_[3]);
  const int16_t gyroZ = toSignedWord(gyroWord_[4], gyroWord_[5]);
  const int16_t accelX = toSignedWord(accelWord_[0], accelWord_[1]);
  const int16_t accelY = toSignedWord(accelWord_[2], accelWord_[3]);
  const int16_t accelZ = toSignedWord(accelWord_[4], accelWord_[5]);

  Sample sample{};
  // Same near-rail diagnostic as the MPU-6050 driver (within 8 counts of full scale).
  const auto nearRail = [](int16_t v) { return v >= 32760 || v <= -32760; };
  if (nearRail(accelX) || nearRail(accelY) || nearRail(accelZ)) sample.qualityFlags |= kAccelNearRail;
  sample.timestampUs = clock_.stamp(nowUs_(), newer);
  const float accelScale = kAccelMgPerLsb / 1000.0f * kStandardGravity;
  sample.accelMps2 = {accelX * accelScale, accelY * accelScale, accelZ * accelScale};
  const float gyroScale = kGyroMdpsPerLsb / 1000.0f * kDegreesToRadians;
  sample.gyroRadps = {gyroX * gyroScale, gyroY * gyroScale, gyroZ * gyroScale};
  const auto overEncodable = [](float v) { return v >= kGyroEncodableRadps || v <= -kGyroEncodableRadps; };
  if (nearRail(gyroX) || nearRail(gyroY) || nearRail(gyroZ) || overEncodable(sample.gyroRadps.x) ||
      overEncodable(sample.gyroRadps.y) || overEncodable(sample.gyroRadps.z)) {
    sample.qualityFlags |= kGyroNearRail;
  }
  sample.temperatureC = temperatureC_;
  out = sample;
  return ReadResult::kSample;
}

}  // namespace openski::imu
