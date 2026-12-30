#pragma once

// Wi-Fi and OTA passwords, kept in the board's settings storage (NVS) so that released firmware, which is
// public, carries none. A build made with include/wifi_config.h writes its values there; a build without it
// reads what is stored.
namespace openski::secrets {
void begin();  // before Wi-Fi and OTA
const char* wifiSsid();
const char* wifiPassword();
const char* otaPassword();
}  // namespace openski::secrets
