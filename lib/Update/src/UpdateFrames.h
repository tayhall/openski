#pragma once

#include <stddef.h>
#include <stdint.h>

#include "UpdateSession.h"

namespace openski::update {

// Update control writes and acknowledgements, little endian (docs/ble-protocol.md).
constexpr uint8_t kBegin = 0x01;
constexpr uint8_t kEnd = 0x02;
constexpr uint8_t kAbort = 0x03;
constexpr uint8_t kConfirm = 0x04;
constexpr uint8_t kDataAck = 0x90;
constexpr size_t kAckSize = 6;
constexpr size_t kDataHeaderSize = 4;  // offset:u32 before the bytes of a data write

struct Control {
  uint8_t opcode = 0;
  uint32_t size = 0;
  uint32_t version = 0;          // build number, signed with the image
  const uint8_t* sig = nullptr;  // points into the parsed frame
  size_t sigLen = 0;
};

inline uint32_t readU32(const uint8_t* p) {
  return static_cast<uint32_t>(p[0]) | (static_cast<uint32_t>(p[1]) << 8) | (static_cast<uint32_t>(p[2]) << 16) |
         (static_cast<uint32_t>(p[3]) << 24);
}

inline bool parseControl(const uint8_t* frame, size_t length, Control& out) {
  if (length == 0) return false;
  out = Control{};
  out.opcode = frame[0];
  if (out.opcode == kEnd || out.opcode == kAbort || out.opcode == kConfirm) return length == 1;
  if (out.opcode != kBegin || length < 10) return false;
  out.size = readU32(frame + 1);
  out.version = readU32(frame + 5);
  out.sigLen = frame[9];
  out.sig = frame + 10;
  return length == 10 + out.sigLen;
}

inline void encodeAck(uint8_t opcode, Result result, uint32_t received, uint8_t* out) {
  out[0] = opcode;
  out[1] = static_cast<uint8_t>(result);
  for (int i = 0; i < 4; ++i) out[2 + i] = static_cast<uint8_t>(received >> (8 * i));
}

}  // namespace openski::update
