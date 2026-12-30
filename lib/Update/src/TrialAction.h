#pragma once

#include <stdint.h>

namespace openski::update {
// What to do at start-up, from whether the bootloader is still waiting for this image to be accepted and whether
// it was installed over Bluetooth. Only Bluetooth installs stay on trial; PC uploads are accepted at once.
enum class TrialAction : uint8_t { kNone, kMarkValid, kHoldTrial, kClearFlag };
inline TrialAction trialAction(bool pendingVerify, bool bleFlag) {
  if (pendingVerify) return bleFlag ? TrialAction::kHoldTrial : TrialAction::kMarkValid;
  return bleFlag ? TrialAction::kClearFlag : TrialAction::kNone;
}
}  // namespace openski::update
