#include "ModeService.h"

#include <Arduino.h>

#include "AbsentPhoneTimer.h"
#include "BluetoothService.h"
#include "RecorderService.h"
#include "WifiService.h"

namespace openski::mode {
namespace {
Mode active = Mode::kDiagnostics;
update::AbsentPhoneTimer absentPhone(5UL * 60UL * 1000UL);
}  // namespace

Mode current() { return active; }

void set(Mode mode) {
  if (mode == active) return;
  active = mode;
  wifi::setEnabled(mode == Mode::kDiagnostics);
  Serial.printf("Mode: %s\n", mode == Mode::kProduction ? "production" : "diagnostics");
}

void tick() {
  if (!absentPhone.due(millis(), production(), bluetooth::connected(), recorder::status().recording)) return;
  Serial.println("No phone for 5 minutes: back to diagnostics");
  set(Mode::kDiagnostics);
}
}  // namespace openski::mode
