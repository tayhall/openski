#include "TrialService.h"

#include <Arduino.h>
#include <Preferences.h>
#include <esp_ota_ops.h>

#include "AppConfig.h"
#include "TrialAction.h"

// The Arduino core accepts any new image at start-up unless this returns true. The core declares it from C.
extern "C" bool verifyRollbackLater() { return true; }

namespace openski::trial {
namespace {
constexpr uint32_t kTrialLimitMs = 5UL * 60UL * 1000UL;
bool trialRunning = false;

void setFlag(bool on) {
  Preferences store;
  if (!store.begin("openski", false)) return;
  store.putBool("ble_trial", on);
  store.end();
}

// Records the running build as the oldest one Bluetooth may install, so a later flash over USB with a lower
// number (PC builds are 0) does not let old releases back in.
void raiseFloor() {
  Preferences store;
  if (!store.begin("openski", false)) return;
  if (config::kBuildNumber > store.getUInt("minbuild", 0)) store.putUInt("minbuild", config::kBuildNumber);
  store.end();
}
}  // namespace

void begin() {
  esp_ota_img_states_t state;
  const bool pending = esp_ota_get_state_partition(esp_ota_get_running_partition(), &state) == ESP_OK &&
                       state == ESP_OTA_IMG_PENDING_VERIFY;
  Preferences store;
  bool flag = false;
  if (store.begin("openski", false)) {
    flag = store.getBool("ble_trial", false);
    store.end();
  }
  switch (update::trialAction(pending, flag)) {
    case update::TrialAction::kMarkValid: esp_ota_mark_app_valid_cancel_rollback(); break;
    case update::TrialAction::kHoldTrial:
      trialRunning = true;
      Serial.println("New firmware on trial: waiting for the app to confirm it");
      break;
    case update::TrialAction::kClearFlag: setFlag(false); break;
    case update::TrialAction::kNone: break;
  }
  if (!trialRunning) raiseFloor();  // this build is accepted
}

void tick() {
  if (!trialRunning || millis() < kTrialLimitMs) return;
  Serial.println("New firmware not confirmed: going back to the previous one");
  Serial.flush();
  esp_ota_mark_app_invalid_rollback_and_reboot();
  trialRunning = false;  // only reached when there is nothing to go back to
}

bool onTrial() { return trialRunning; }

bool confirm() {
  if (!trialRunning || esp_ota_mark_app_valid_cancel_rollback() != ESP_OK) return false;
  trialRunning = false;
  setFlag(false);
  raiseFloor();
  Serial.println("New firmware confirmed");
  return true;
}

void markInstalledByBle() { setFlag(true); }

uint32_t minimumBuild() {
  Preferences store;
  uint32_t stored = 0;
  if (store.begin("openski", true)) {
    stored = store.getUInt("minbuild", 0);
    store.end();
  }
  // While on trial the running build is not yet accepted, so it does not raise the floor.
  return !trialRunning && config::kBuildNumber > stored ? config::kBuildNumber : stored;
}
}  // namespace openski::trial
