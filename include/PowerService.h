#pragma once

#include <stddef.h>
#include <stdint.h>

// Automatic light sleep between samples. Only builds whose libraries have power management (framework
// "arduino, espidf", see sdkconfig.defaults) sleep; in any other build this does nothing.
namespace openski::power {
void tick();
uint32_t loopDelayMs();
void requestBench(uint32_t seconds);  // doze in diagnostics mode for up to 10 minutes; 0 ends it
size_t report(char* out, size_t capacity);  // state and sleep statistics as text
}  // namespace openski::power
