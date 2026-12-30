#include "OtaService.h"

#include <Arduino.h>
#include <ArduinoOTA.h>

#include "AppConfig.h"
#include "SecretStore.h"
#include "TrialService.h"
#include "UnitIdentity.h"
#include "WifiService.h"

namespace openski::ota {
namespace {
bool started = false;
}  // namespace

void tick() {
  if (secrets::otaPassword()[0] == '\0') return;
  if (!wifi::connected()) {
    // Wi-Fi went away (production mode or a drop); restart OTA cleanly when it returns.
    if (started) {
      ArduinoOTA.end();
      started = false;
    }
    return;
  }

  if (!started) {
    ArduinoOTA.setHostname(identity::hostname());
    ArduinoOTA.setPassword(secrets::otaPassword());
    ArduinoOTA.onStart([]() { Serial.println("OTA update started"); });
    ArduinoOTA.onEnd([]() {
      trial::clearBleFlag();  // a PC upload is never on trial, even one made during a Bluetooth trial
      Serial.println("OTA update finished");
    });
    ArduinoOTA.onError([](ota_error_t error) {
      Serial.printf("OTA error: %u\n", static_cast<unsigned>(error));
    });
    ArduinoOTA.begin();
    started = true;
    Serial.printf("OTA ready: %s:3232\n", identity::hostname());
  }

  ArduinoOTA.handle();
}
}  // namespace openski::ota
