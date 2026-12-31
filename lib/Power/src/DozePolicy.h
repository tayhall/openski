#pragma once

namespace openski::power {
struct DozeInputs {
  bool production;    // on-snow mode: Wi-Fi off
  bool benchRequest;  // forced for a bounded time from the diagnostics HTTP endpoint
  bool downloading;   // a recording is going to the phone
  bool updating;      // a firmware transfer is running or a restart is due
  bool onTrial;       // new firmware not yet confirmed by the app
};

// Light sleep only where nothing needs speed. Diagnostics mode (the default after every start) stays awake, so
// a power cycle always gets back to a board that behaves as before.
inline bool shouldDoze(const DozeInputs& in) {
  if (in.downloading || in.updating || in.onTrial) return false;
  return in.production || in.benchRequest;
}
}  // namespace openski::power
