// Host test for the compact flash download (lib/Transfer/src/CompactRecords.h).
//   g++ -std=gnu++17 -Ilib/Transfer/src tools/test_compact_records.cpp
//   ... --emit   writes the fixture the Android decoder is checked against
//   ... --check <file>   fails if that file no longer matches the encoder
#include <cassert>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <sstream>
#include <string>
#include <vector>

#include "CompactRecords.h"

using openski::transfer::encodeCompact;
using openski::transfer::kRecordBytes;
using openski::transfer::RecordWindow;

namespace {
void put(std::vector<uint8_t>& out, uint32_t time, const int16_t (&values)[6]) {
  for (int i = 0; i < 4; ++i) out.push_back(static_cast<uint8_t>(time >> (8 * i)));
  for (int16_t value : values) {
    out.push_back(static_cast<uint8_t>(value));
    out.push_back(static_cast<uint8_t>(static_cast<uint16_t>(value) >> 8));
  }
}

// Steady sampling with jitter and flags, a jump in every reading, both int16 extremes and a timestamp wrap.
std::vector<uint8_t> awkwardRecords() {
  std::vector<uint8_t> out;
  uint32_t time = 0xffffffffu - 200000u;
  uint32_t noise = 12345;
  for (int n = 0; n < 120; ++n) {
    noise = noise * 1103515245u + 12345u;
    time += 9616u + (noise >> 16) % 24u;
    int16_t v[6];
    for (int i = 0; i < 6; ++i) v[i] = static_cast<int16_t>((i == 2 ? 981 : 0) + static_cast<int>((noise >> i) % 9) - 4);
    if (n == 40) for (int i = 0; i < 6; ++i) v[i] = 32767;
    if (n == 41) for (int i = 0; i < 6; ++i) v[i] = -32768;
    if (n >= 80 && n < 95) for (int i = 0; i < 6; ++i) v[i] = static_cast<int16_t>(noise >> (i + 3));
    if (n == 100) time += 5000000u;
    put(out, (time & ~7u) | (n % 17 == 0 ? (n % 8) : 0), v);
  }
  return out;
}

// Splits the records into packet bodies exactly as the boot does.
std::vector<std::vector<uint8_t>> packets(const std::vector<uint8_t>& records, size_t capacity) {
  std::vector<std::vector<uint8_t>> out;
  const size_t total = records.size() / kRecordBytes;
  for (size_t next = 0; next < total;) {
    std::vector<uint8_t> body(capacity);
    size_t used = 0;
    body.resize(encodeCompact(records.data() + next * kRecordBytes, total - next, body.data(), capacity, used));
    assert(used > 0);
    next += used;
    out.push_back(body);
  }
  return out;
}

std::string hex(const std::vector<uint8_t>& bytes) {
  static const char* digits = "0123456789abcdef";
  std::string out;
  for (uint8_t b : bytes) { out += digits[b >> 4]; out += digits[b & 15]; }
  return out;
}

std::string fixture() {
  const auto records = awkwardRecords();
  std::ostringstream out;
  out << "# Written by tools/test_compact_records.cpp --emit. Line 'r' is the records; each 'p' is a packet body.\n";
  out << "r " << hex(records) << "\n";
  for (const auto& body : packets(records, 240)) out << "p " << hex(body) << "\n";
  return out.str();
}
}  // namespace

int main(int argc, char** argv) {
  if (argc > 1 && std::strcmp(argv[1], "--emit") == 0) {
    std::fputs(fixture().c_str(), stdout);
    return 0;
  }
  if (argc > 2 && std::strcmp(argv[1], "--check") == 0) {
    std::ifstream in(argv[2], std::ios::binary);
    std::string found((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
    std::string plain;
    for (char c : found) if (c != '\r') plain += c;
    if (plain != fixture()) { std::puts("compact records fixture is stale: re-emit it"); return 1; }
    return 0;
  }

  const auto records = awkwardRecords();
  const size_t total = records.size() / kRecordBytes;

  // A packet never overflows, and a still boot gets far more than the 15 whole records that fit today.
  const auto bodies = packets(records, 240);
  for (const auto& body : bodies) assert(body.size() <= 240);
  size_t firstPacket = 0;
  { uint8_t body[240]; encodeCompact(records.data(), total, body, 240, firstPacket); }
  assert(firstPacket >= 24);

  // The smallest packet still carries one record; one too small for a record carries nothing.
  uint8_t small[16];
  size_t used = 99;
  assert(encodeCompact(records.data(), total, small, 16, used) == 16 && used == 1);
  assert(std::memcmp(small, records.data(), 16) == 0);
  assert(encodeCompact(records.data(), total, small, 15, used) == 0 && used == 0);

  // The window only ever reads forwards unless the phone asks to go back.
  RecordWindow window;
  std::vector<uint32_t> reads;
  auto read = [&](uint32_t first, uint8_t* out, size_t max, size_t& got) {
    reads.push_back(first);
    got = first >= total ? 0 : (total - first < max ? total - first : max);
    std::memcpy(out, records.data() + first * kRecordBytes, got * kRecordBytes);
    return true;
  };
  assert(window.fill(0, read) && window.count() == RecordWindow::kRecords);
  assert(window.fill(29, read) && window.count() == RecordWindow::kRecords);
  assert(std::memcmp(window.data(), records.data() + 29 * kRecordBytes, window.count() * kRecordBytes) == 0);
  assert(reads.size() == 2 && reads[1] == RecordWindow::kRecords);
  assert(window.fill(5, read));  // a rewind
  assert(std::memcmp(window.data(), records.data() + 5 * kRecordBytes, window.count() * kRecordBytes) == 0);
  assert(window.fill(static_cast<uint32_t>(total - 3), read) && window.count() == 3);
  window.reset();
  assert(!window.fill(static_cast<uint32_t>(total), read));

  std::puts("compact records ok");
  return 0;
}
