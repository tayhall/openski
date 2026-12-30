#pragma once

#ifndef OPENSKI_BUILD_ID
#define OPENSKI_BUILD_ID "unknown"
#endif

#if __has_include("wifi_config.h")
#include "wifi_config.h"
#else
#define OPENSKI_WIFI_SSID ""
#define OPENSKI_WIFI_PASSWORD ""
#define OPENSKI_OTA_PASSWORD ""
#endif

namespace openski::config {
inline constexpr char kWifiSsid[] = OPENSKI_WIFI_SSID;
inline constexpr char kWifiPassword[] = OPENSKI_WIFI_PASSWORD;
inline constexpr char kOtaPassword[] = OPENSKI_OTA_PASSWORD;
#ifndef OPENSKI_HOSTNAME
#define OPENSKI_HOSTNAME "ski"
#endif
inline constexpr char kHostname[] = OPENSKI_HOSTNAME;
inline constexpr char kBuildId[] = OPENSKI_BUILD_ID;
// What a Bluetooth update must be signed for, and this build's number (the release workflow's run number; 0 for
// PC builds). The boot refuses a Bluetooth update with a lower number than it has accepted.
#ifndef OPENSKI_TARGET
#define OPENSKI_TARGET "unknown"
#endif
#ifndef OPENSKI_BUILD_NUMBER
#define OPENSKI_BUILD_NUMBER 0
#endif
inline constexpr char kTarget[] = OPENSKI_TARGET;
inline constexpr uint32_t kBuildNumber = OPENSKI_BUILD_NUMBER;
inline constexpr char kBleName[] = "OpenSki-ski";
#ifndef OPENSKI_IMU_SDA_PIN
#define OPENSKI_IMU_SDA_PIN 21
#endif
#ifndef OPENSKI_IMU_SCL_PIN
#define OPENSKI_IMU_SCL_PIN 22
#endif
inline constexpr int kImuSdaPin = OPENSKI_IMU_SDA_PIN;
inline constexpr int kImuSclPin = OPENSKI_IMU_SCL_PIN;
// 0x68 for the MPU-6050; the LSM6DSOX builds (OPENSKI_IMU_LSM6DSOX) use 0x6A (0x6B with SDO high).
#ifndef OPENSKI_IMU_I2C_ADDRESS
#ifdef OPENSKI_IMU_LSM6DSOX
#define OPENSKI_IMU_I2C_ADDRESS 0x6A
#else
#define OPENSKI_IMU_I2C_ADDRESS 0x68
#endif
#endif
inline constexpr uint8_t kImuI2cAddress = OPENSKI_IMU_I2C_ADDRESS;
// Nominal IMU output rate, for capacity estimates and messages only. Every consumer takes its time step
// from the sample timestamps, so a rate other than 100 Hz needs no resampling. The LSM6DSOX has no 100 Hz
// setting and runs at 104 Hz; the recorder keeps every sample with its own timestamp.
#ifdef OPENSKI_IMU_LSM6DSOX
inline constexpr unsigned kImuNominalRateHz = 104;
#else
inline constexpr unsigned kImuNominalRateHz = 100;
#endif
inline constexpr uint32_t kImuI2cFrequencyHz = 400000;
// Battery sense: an ADC1 pin at the midpoint of a resistor divider across the cell. Only builds that
// define OPENSKI_BATTERY_ADC_PIN sample it. The ratio is (top + bottom) / bottom: 2.0 for 1k + 1k.
#ifdef OPENSKI_BATTERY_ADC_PIN
inline constexpr int kBatteryAdcPin = OPENSKI_BATTERY_ADC_PIN;
#else
inline constexpr int kBatteryAdcPin = -1;
#endif
#ifndef OPENSKI_BATTERY_DIVIDER_RATIO
#define OPENSKI_BATTERY_DIVIDER_RATIO 2.0f
#endif
inline constexpr float kBatteryDividerRatio = OPENSKI_BATTERY_DIVIDER_RATIO;
// Optional: the IMU's interrupt pin wired to an RTC-capable GPIO (e.g. D3 = GPIO4). With it the movement sleep
// is an ESP32 deep sleep woken by the IMU's own wake-up detector; without it the board light-sleeps and polls.
// OPENSKI_IMU_INT_USES_INT2 selects the IMU's INT2 pad instead of INT1.
#ifdef OPENSKI_IMU_INT_PIN
inline constexpr int kImuInterruptPin = OPENSKI_IMU_INT_PIN;
#else
inline constexpr int kImuInterruptPin = -1;
#endif
#ifdef OPENSKI_IMU_INT_USES_INT2
inline constexpr bool kImuInterruptUsesInt2 = true;
#else
inline constexpr bool kImuInterruptUsesInt2 = false;
#endif
// Optional: the divider's bottom resistor goes to this GPIO instead of GND. Driven low it completes the
// divider; left as an input it breaks it, so the divider draws nothing while the board is in deep sleep.
#ifdef OPENSKI_BATTERY_DIVIDER_ENABLE_PIN
inline constexpr int kBatteryDividerEnablePin = OPENSKI_BATTERY_DIVIDER_ENABLE_PIN;
#else
inline constexpr int kBatteryDividerEnablePin = -1;
#endif
// Which sensor axis points up the leg, forward and sideways when the board sits in its cuff clip,
// and the sign that makes it point that way. Assumed for the first mounting: board length (y) up
// the leg, holes edge (x) forward, header side (z) as the lateral axis. Confirm against the real
// mounting and override with build flags if the board sits differently. Mount both boards the same
// way on the outer side of each cuff and flash identical firmware: the app mirrors the right boot's
// roll, so no per-boot build is needed.
#ifndef OPENSKI_MOUNT_UP_AXIS
#define OPENSKI_MOUNT_UP_AXIS 1
#endif
#ifndef OPENSKI_MOUNT_UP_SIGN
#define OPENSKI_MOUNT_UP_SIGN 1
#endif
#ifndef OPENSKI_MOUNT_FORWARD_AXIS
#define OPENSKI_MOUNT_FORWARD_AXIS 0
#endif
#ifndef OPENSKI_MOUNT_FORWARD_SIGN
#define OPENSKI_MOUNT_FORWARD_SIGN 1
#endif
#ifndef OPENSKI_MOUNT_LATERAL_AXIS
#define OPENSKI_MOUNT_LATERAL_AXIS 2
#endif
#ifndef OPENSKI_MOUNT_LATERAL_SIGN
#define OPENSKI_MOUNT_LATERAL_SIGN 1
#endif
inline constexpr uint8_t kMountUpAxis = OPENSKI_MOUNT_UP_AXIS;
inline constexpr int8_t kMountUpSign = OPENSKI_MOUNT_UP_SIGN;
inline constexpr uint8_t kMountForwardAxis = OPENSKI_MOUNT_FORWARD_AXIS;
inline constexpr int8_t kMountForwardSign = OPENSKI_MOUNT_FORWARD_SIGN;
inline constexpr uint8_t kMountLateralAxis = OPENSKI_MOUNT_LATERAL_AXIS;
inline constexpr int8_t kMountLateralSign = OPENSKI_MOUNT_LATERAL_SIGN;
}  // namespace openski::config
