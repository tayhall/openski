#include "SecretStore.h"

#include <Arduino.h>
#include <Preferences.h>

#include "AppConfig.h"

namespace openski::secrets {
namespace {
String ssid, password, ota;

String load(Preferences& store, const char* key, const char* compiled) {
  const String stored = store.getString(key, "");
  if (compiled[0] == '\0') return stored;  // never overwrite a stored value with nothing
  if (stored != compiled) store.putString(key, compiled);
  return compiled;
}
}  // namespace

void begin() {
  Preferences store;
  const bool open = store.begin("openski", false);
  if (!open) Serial.println("Settings storage unavailable: using built-in values");
  ssid = open ? load(store, "ssid", config::kWifiSsid) : String(config::kWifiSsid);
  password = open ? load(store, "wifipass", config::kWifiPassword) : String(config::kWifiPassword);
  ota = open ? load(store, "otapass", config::kOtaPassword) : String(config::kOtaPassword);
  if (open) store.end();
}

const char* wifiSsid() { return ssid.c_str(); }
const char* wifiPassword() { return password.c_str(); }
const char* otaPassword() { return ota.c_str(); }
}  // namespace openski::secrets
