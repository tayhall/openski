#pragma once

#include <stdint.h>

// A firmware installed over Bluetooth is on trial: unless the app confirms it within 5 minutes, or if the board
// resets first, the bootloader goes back to the previous one.
namespace openski::trial {
void begin();
void tick();
bool onTrial();
bool confirm();           // false when not on trial
void markInstalledByBle();
uint32_t minimumBuild();  // oldest build number a Bluetooth update may install
}  // namespace openski::trial
