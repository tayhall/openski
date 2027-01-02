#pragma once

// The compact flash download (marker D2, docs/ble-protocol.md). A packet body is the first 16-byte record whole,
// then each later record as its change from the one before:
//   time:      varint of (zigzag(step - previous step) << 3 | flags), step in 8 us units, previous step 0 at the
//              start of each packet, flags being the low three bits of the timestamp
//   6 readings: varint of zigzag(difference)
// Lossless: the phone rebuilds the exact records. Each packet stands alone, so a lost one is simply sent again.

#include <stddef.h>
#include <stdint.h>
#include <string.h>

namespace openski::transfer {
constexpr size_t kRecordBytes = 16;

namespace detail {
inline size_t varint(uint64_t value, uint8_t* out) {
  size_t n = 0;
  while (value >= 0x80) { out[n++] = static_cast<uint8_t>(value | 0x80); value >>= 7; }
  out[n++] = static_cast<uint8_t>(value);
  return n;
}
inline uint32_t zigzag(int32_t v) { return (static_cast<uint32_t>(v) << 1) ^ static_cast<uint32_t>(v >> 31); }
inline uint32_t time(const uint8_t* record) {
  return static_cast<uint32_t>(record[0]) | (static_cast<uint32_t>(record[1]) << 8) |
         (static_cast<uint32_t>(record[2]) << 16) | (static_cast<uint32_t>(record[3]) << 24);
}
inline int16_t reading(const uint8_t* record, int i) {
  return static_cast<int16_t>(static_cast<uint16_t>(record[4 + 2 * i] | (record[5 + 2 * i] << 8)));
}
}  // namespace detail

// Fills `out` with as many of the `count` records as fit; `used` says how many. Returns the bytes written.
inline size_t encodeCompact(const uint8_t* records, size_t count, uint8_t* out, size_t capacity, size_t& used) {
  used = 0;
  if (count == 0 || capacity < kRecordBytes) return 0;
  memcpy(out, records, kRecordBytes);
  size_t length = kRecordBytes;
  used = 1;
  uint32_t previousStep = 0;
  while (used < count) {
    const uint8_t* last = records + (used - 1) * kRecordBytes;
    const uint8_t* next = records + used * kRecordBytes;
    const uint32_t step = ((detail::time(next) & ~7u) - (detail::time(last) & ~7u)) >> 3;
    const int32_t change = static_cast<int32_t>(step - previousStep);
    uint8_t encoded[32];
    size_t n = detail::varint((static_cast<uint64_t>(detail::zigzag(change)) << 3) | (detail::time(next) & 7u), encoded);
    for (int i = 0; i < 6; ++i)
      n += detail::varint(detail::zigzag(detail::reading(next, i) - detail::reading(last, i)), encoded + n);
    if (length + n > capacity) break;
    memcpy(out + length, encoded, n);
    length += n;
    previousStep = step;
    ++used;
  }
  return length;
}

// The records read ahead of what has been sent. Flash seeks are slow on a large file, so records a packet had no
// room for are kept, and the file is only read forwards unless the phone asks to go back.
class RecordWindow {
 public:
  static constexpr size_t kRecords = 64;

  void reset() { first_ = 0; count_ = 0; }
  const uint8_t* data() const { return data_; }
  size_t count() const { return count_; }

  // Makes the window start at `offset`. `read(first, out, max, got)` reads records and returns false on error.
  template <typename Read>
  bool fill(uint32_t offset, Read read) {
    if (offset >= first_ && offset - first_ <= count_) {
      const size_t sent = offset - first_;
      count_ -= sent;
      memmove(data_, data_ + sent * kRecordBytes, count_ * kRecordBytes);
    } else {
      count_ = 0;
    }
    first_ = offset;
    if (count_ < kRecords) {
      size_t got = 0;
      if (!read(static_cast<uint32_t>(first_ + count_), data_ + count_ * kRecordBytes, kRecords - count_, got))
        return false;
      count_ += got;
    }
    return count_ > 0;
  }

 private:
  uint8_t data_[kRecords * kRecordBytes]{};
  uint32_t first_ = 0;
  size_t count_ = 0;
};
}  // namespace openski::transfer
