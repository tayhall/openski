#include "UpdateService.h"

#include <Arduino.h>
#include <Update.h>
#include <mbedtls/pk.h>
#include <mbedtls/sha256.h>
#include <string.h>

#include <freertos/FreeRTOS.h>
#include <freertos/queue.h>

#include "AppConfig.h"
#include "Breadcrumb.h"
#include "BatteryService.h"
#include "ImuService.h"
#include "RecorderService.h"
#include "TrialService.h"
#include "UpdateFrames.h"
#include "UpdateSession.h"
#include "update_key.h"

namespace openski::updater {
namespace {
constexpr uint32_t kAckEveryBlocks = 16;
constexpr uint32_t kGapNoticeMs = 500;
constexpr uint32_t kRestartDelayMs = 1000;  // lets the last acknowledgement leave

class FlashSink final : public update::Sink {
 public:
  bool begin(uint32_t size, uint32_t version) override {
    if (!Update.begin(size)) return false;
    mbedtls_sha256_init(&sha_);
    mbedtls_sha256_starts_ret(&sha_, 0);
    uint8_t number[4];
    for (int i = 0; i < 4; ++i) number[i] = static_cast<uint8_t>(version >> (8 * i));
    mbedtls_sha256_update_ret(&sha_, reinterpret_cast<const uint8_t*>(config::kTarget), strlen(config::kTarget) + 1);
    mbedtls_sha256_update_ret(&sha_, number, sizeof(number));
    return true;
  }
  bool write(const uint8_t* data, size_t length) override {
    mbedtls_sha256_update_ret(&sha_, data, length);
    breadcrumb::at("update flash", length);
    return Update.write(const_cast<uint8_t*>(data), length) == length;
  }
  bool verify(const uint8_t* signature, size_t length) override {
    uint8_t hash[32];
    breadcrumb::at("update verify");
    mbedtls_sha256_finish_ret(&sha_, hash);
    mbedtls_pk_context key;
    mbedtls_pk_init(&key);
    const bool ok =
        mbedtls_pk_parse_public_key(&key, reinterpret_cast<const uint8_t*>(update::kPublicKeyPem),
                                    sizeof(update::kPublicKeyPem)) == 0 &&
        mbedtls_pk_verify(&key, MBEDTLS_MD_SHA256, hash, sizeof(hash), signature, length) == 0;
    mbedtls_pk_free(&key);
    return ok;
  }
  bool commit() override { return Update.end(true); }
  void abort() override { Update.abort(); }

 private:
  mbedtls_sha256_context sha_;
};

struct Write {
  bool data;
  uint16_t length;
  uint8_t bytes[kMaxWriteBytes];
};

FlashSink sink;
update::UpdateSession session(sink);
QueueHandle_t queue = nullptr;
NotifyFn send = nullptr;
volatile bool disconnected = false;
uint32_t blocksSinceAck = 0;
uint32_t lastGapNoticeMs = 0;
uint32_t restartAtMs = 0;

// Firmware is only accepted once it has run a while and is really delivering samples, not just initialised.
bool sensorProven() {
  constexpr uint32_t kMinUptimeMs = 10000;
  constexpr uint32_t kMinSamples = 500;  // about 5 s at 104 Hz
  return millis() >= kMinUptimeMs && imu::monitor().stats().ready && imu::monitor().hasSample() &&
         imu::monitor().stats().samples >= kMinSamples;
}

void ack(uint8_t opcode, update::Result result) {
  uint8_t frame[update::kAckSize];
  update::encodeAck(opcode, result, session.received(), frame);
  breadcrumb::at("update ack", session.received());
  if (send != nullptr) send(frame, sizeof(frame));
}

void enqueue(bool data, const uint8_t* bytes, size_t length) {
  if (queue == nullptr || length == 0 || length > kMaxWriteBytes) return;
  Write write{};
  write.data = data;
  write.length = static_cast<uint16_t>(length);
  memcpy(write.bytes, bytes, length);
  xQueueSend(queue, &write, 0);  // a dropped data block shows up as a gap and is sent again
}

void handleControl(const Write& write) {
  update::Control control;
  if (!update::parseControl(write.bytes, write.length, control)) {
    ack(static_cast<uint8_t>(write.bytes[0] | 0x80), update::Result::kInvalid);
    return;
  }
  const uint8_t reply = static_cast<uint8_t>(control.opcode | 0x80);
  switch (control.opcode) {
    case update::kBegin: {
      const recorder::Status state = recorder::status();
      const battery::Reading cell = battery::reading();
      blocksSinceAck = 0;
      session.touch(millis());
      ack(reply, session.begin(control.size, control.sig, control.sigLen, state.recording, state.hasSession,
                               cell.volts, cell.valid, control.version, trial::minimumBuild(), trial::onTrial()));
      break;
    }
    case update::kEnd: {
      // Marked before the slot switches: losing power in between must still leave the new image on trial.
      // Only an end that acts on a transfer touches the mark, so a stray or repeated one cannot clear it.
      const bool acting = session.active();
      if (acting) trial::markInstalledByBle();
      const update::Result result = session.end();
      ack(reply, result);
      if (result == update::Result::kOk) restartAtMs = millis() + kRestartDelayMs;
      else if (acting) trial::clearBleFlag();
      break;
    }
    case update::kAbort:
      session.abort();
      ack(reply, update::Result::kOk);
      break;
    case update::kConfirm:
      // Not on the sender's word alone: firmware that cannot read its sensor is never accepted.
      ack(reply, sensorProven() && trial::confirm() ? update::Result::kOk : update::Result::kInvalid);
      break;
  }
}

void handleData(const Write& write) {
  if (write.length <= update::kDataHeaderSize) return;
  const uint32_t offset = update::readU32(write.bytes);
  const size_t length = write.length - update::kDataHeaderSize;
  session.touch(millis());
  breadcrumb::at("update data", offset);
  const update::Result result = session.data(offset, write.bytes + update::kDataHeaderSize, length);
  if (result != update::Result::kOk) {
    blocksSinceAck = 0;
    if (result != update::Result::kBadOffset || millis() - lastGapNoticeMs >= kGapNoticeMs) {
      lastGapNoticeMs = millis();
      ack(update::kDataAck, result);
    }
    return;
  }
  // Repeats count too: if an acknowledgement was lost, resending the window must produce another.
  if (++blocksSinceAck >= kAckEveryBlocks || offset + length >= session.size()) {
    blocksSinceAck = 0;
    ack(update::kDataAck, result);
  }
}
}  // namespace

void begin(NotifyFn notify) {
  send = notify;
  queue = xQueueCreate(32, sizeof(Write));
}

void onControlWrite(const uint8_t* bytes, size_t length) { enqueue(false, bytes, length); }
void onDataWrite(const uint8_t* bytes, size_t length) { enqueue(true, bytes, length); }
void onDisconnect() { disconnected = true; }

void tick() {
  if (restartAtMs != 0 && static_cast<int32_t>(millis() - restartAtMs) >= 0) esp_restart();
  if (queue == nullptr) return;
  if (disconnected) {
    disconnected = false;
    xQueueReset(queue);
    session.abort();
  }
  Write write;
  while (xQueueReceive(queue, &write, 0) == pdTRUE) {
    if (write.data) handleData(write);
    else handleControl(write);
  }
  if (session.expired(millis(), 60000)) {
    Serial.println("Firmware transfer abandoned: nothing received for a minute");
    session.abort();
  }
}

bool active() { return session.active() || restartAtMs != 0; }

size_t info(uint8_t* out, size_t capacity) {
  const size_t targetLength = strlen(config::kTarget) + 1;
  const size_t buildLength = strlen(config::kBuildId) + 1;
  const size_t length = 10 + targetLength + buildLength;
  if (length > capacity) return 0;
  out[0] = 1;
  out[1] = trial::onTrial() ? 1 : 0;
  for (int i = 0; i < 4; ++i) {
    out[2 + i] = static_cast<uint8_t>(session.received() >> (8 * i));
    out[6 + i] = static_cast<uint8_t>(config::kBuildNumber >> (8 * i));
  }
  memcpy(out + 10, config::kTarget, targetLength);
  memcpy(out + 10 + targetLength, config::kBuildId, buildLength);
  return length;
}
}  // namespace openski::updater
