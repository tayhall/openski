#pragma once

#include <stddef.h>
#include <stdint.h>

namespace openski::magnetometer {
// Latest raw LIS3MDL reading. Present only on builds with OPENSKI_MAG_LIS3MDL (the left boot);
// elsewhere every call is a no-op and present() is false.
struct Status {
  bool present;          // the sensor answered and is being read
  bool hasSample;
  int16_t rawX, rawY, rawZ;
  uint32_t samples;      // samples read since boot
  uint32_t readErrors;   // failed reads since boot
  uint8_t address;       // 0x1C or 0x1E once found, else 0
};

void begin();
void tick();
Status status();
// Writes every address answering on the sensor bus as "0x1c,0x6a". Loop task only: it uses the bus.
void scanBus(char* out, size_t size);
}  // namespace openski::magnetometer
