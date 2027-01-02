#pragma once

namespace openski::transfer {
// Whether a recording store that will not mount may be formatted. One that has never mounted is a new board. One
// that has may hold a run not yet copied, so it is kept (it can be read over USB) until the boot has been switched
// on three times without mounting it; after that, being able to record again matters more.
inline bool mayFormatStorage(bool hasMountedBefore, unsigned failedPowerOns) {
  return !hasMountedBefore || failedPowerOns >= 3;
}
}  // namespace openski::transfer
