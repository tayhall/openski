#pragma once

#include <stddef.h>
#include <stdint.h>

// Firmware update over Bluetooth (docs/ble-protocol.md). The BLE callbacks only queue writes; tick() on the loop
// task does the flash work, in order.
namespace openski::updater {
constexpr size_t kMaxWriteBytes = 248;
constexpr size_t kMaxInfoBytes = 96;

using NotifyFn = void (*)(const uint8_t* frame, size_t length);

void begin(NotifyFn notify);
void onControlWrite(const uint8_t* bytes, size_t length);  // BLE task
void onDataWrite(const uint8_t* bytes, size_t length);     // BLE task
void onDisconnect();                                       // BLE task
void tick();
bool active();  // a transfer is in progress or a restart is pending
size_t info(uint8_t* out, size_t capacity);  // [1][onTrial][received u32][build u32]target\0build\0
}  // namespace openski::updater
