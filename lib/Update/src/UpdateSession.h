#pragma once

#include <stddef.h>
#include <stdint.h>

#include "BatteryMath.h"

namespace openski::update {

enum class Result : uint8_t {
  kOk = 0,
  kRecording = 1,
  kDataHeld = 2,
  kLowBattery = 3,
  kBadSize = 4,
  kBadOffset = 5,
  kBadSignature = 6,
  kFlashError = 7,
  kInvalid = 8,
  kOldBuild = 9,
  kOnTrial = 10,
};

constexpr uint32_t kMaxImageBytes = 0x200000;  // one app slot
constexpr size_t kMaxSignatureBytes = 72;      // ECDSA P-256, DER
constexpr float kMinUpdateVolts = 3.6f;

// Where the image goes: flash on the board, memory in the host test.
struct Sink {
  virtual bool begin(uint32_t size, uint32_t version) = 0;  // version is part of what is signed
  virtual bool write(const uint8_t* data, size_t length) = 0;
  virtual bool verify(const uint8_t* signature, size_t length) = 0;  // over everything written
  virtual bool commit() = 0;                                          // boot the new image next
  virtual void abort() = 0;

 protected:
  ~Sink() = default;
};

// Rules of one firmware transfer: what may start it, in-order data only, and nothing is committed unless
// every byte arrived and the signature holds.
class UpdateSession {
 public:
  explicit UpdateSession(Sink& sink) : sink_(sink) {}

  Result begin(uint32_t size, const uint8_t* signature, size_t signatureLength, bool recording, bool dataHeld,
               float cellVolts, bool cellValid, uint32_t version = 0, uint32_t minVersion = 0, bool onTrial = false) {
    // The spare slot holds the version to roll back to until this one is confirmed.
    // Likewise once an image is committed and the restart is pending.
    if (onTrial || committed_) return Result::kOnTrial;
    if (recording) return Result::kRecording;
    if (dataHeld) return Result::kDataHeld;
    // Under kImplausibleVolts there is no cell at all (mains powered, sense pin unconnected).
    if (cellValid && cellVolts >= battery::kImplausibleVolts && cellVolts < kMinUpdateVolts) return Result::kLowBattery;
    if (signatureLength == 0 || signatureLength > kMaxSignatureBytes) return Result::kInvalid;
    if (size == 0 || size > kMaxImageBytes) return Result::kBadSize;
    // Releases are public and stay validly signed, so without this anyone in range could put an old one back.
    if (version < minVersion) return Result::kOldBuild;
    abort();
    if (!sink_.begin(size, version)) return Result::kFlashError;
    for (size_t i = 0; i < signatureLength; ++i) signature_[i] = signature[i];
    signatureLength_ = signatureLength;
    size_ = size;
    received_ = 0;
    active_ = true;
    return Result::kOk;
  }

  Result data(uint32_t offset, const uint8_t* bytes, size_t length) {
    if (!active_) return Result::kInvalid;
    if (offset <= received_ && length <= received_ - offset) return Result::kOk;  // a repeat after a rewind
    if (offset != received_) return Result::kBadOffset;
    if (length > size_ - received_) return Result::kBadSize;
    if (!sink_.write(bytes, length)) {
      abort();
      return Result::kFlashError;
    }
    received_ += static_cast<uint32_t>(length);
    return Result::kOk;
  }

  Result end() {
    if (committed_) return Result::kOk;  // the sender repeating itself must not look like a failure
    if (!active_) return Result::kInvalid;
    if (received_ != size_) return Result::kBadSize;
    if (!sink_.verify(signature_, signatureLength_)) {
      abort();
      return Result::kBadSignature;
    }
    active_ = false;
    committed_ = sink_.commit();
    return committed_ ? Result::kOk : Result::kFlashError;
  }

  void abort() {
    if (active_) sink_.abort();
    active_ = false;
    received_ = 0;
  }

  // A transfer the sender has abandoned with the link still up would otherwise block recording and sleep.
  void touch(uint32_t nowMs) { lastMs_ = nowMs; }
  bool expired(uint32_t nowMs, uint32_t limitMs) const { return active_ && nowMs - lastMs_ >= limitMs; }

  uint32_t received() const { return received_; }
  uint32_t size() const { return size_; }
  bool active() const { return active_; }

 private:
  Sink& sink_;
  uint8_t signature_[kMaxSignatureBytes]{};
  size_t signatureLength_ = 0;
  uint32_t size_ = 0;
  uint32_t received_ = 0;
  uint32_t lastMs_ = 0;
  bool active_ = false;
  bool committed_ = false;
};

}  // namespace openski::update
