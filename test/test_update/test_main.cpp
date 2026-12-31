#include <unity.h>

#include <string.h>
#include <vector>

#include "AbsentPhoneTimer.h"
#include "TrialAction.h"
#include "UpdateFrames.h"
#include "UpdateSession.h"

using openski::update::AbsentPhoneTimer;

void setUp() {}
void tearDown() {}

void absent_phone_reverts_after_limit() {
  AbsentPhoneTimer t(300000);
  TEST_ASSERT_FALSE(t.due(1000, true, false, false));
  TEST_ASSERT_FALSE(t.due(300999, true, false, false));
  TEST_ASSERT_TRUE(t.due(301000, true, false, false));
}

void connection_recording_or_diagnostics_restarts_the_count() {
  const bool cases[3][3] = {{true, true, false}, {true, false, true}, {false, false, false}};
  for (const auto& c : cases) {
    AbsentPhoneTimer t(300000);
    t.due(0, true, false, false);
    TEST_ASSERT_FALSE(t.due(200000, c[0], c[1], c[2]));
    TEST_ASSERT_FALSE(t.due(300000, true, false, false));
    TEST_ASSERT_TRUE(t.due(600000, true, false, false));
  }
}

void count_survives_clock_rollover() {
  AbsentPhoneTimer t(300000);
  TEST_ASSERT_FALSE(t.due(0xFFFFFFFFu - 100000u, true, false, false));
  TEST_ASSERT_FALSE(t.due(199998u, true, false, false));
  TEST_ASSERT_TRUE(t.due(199999u, true, false, false));
}

namespace {
using namespace openski::update;

struct FakeSink : Sink {
  bool signatureOk = true, writeOk = true;
  int begins = 0, commits = 0, aborts = 0;
  std::vector<uint8_t> bytes;
  uint32_t version = 0;
  bool begin(uint32_t, uint32_t v) override { version = v; ++begins; bytes.clear(); return true; }
  bool write(const uint8_t* d, size_t n) override { bytes.insert(bytes.end(), d, d + n); return writeOk; }
  bool verify(const uint8_t*, size_t) override { return signatureOk; }
  bool commit() override { ++commits; return true; }
  void abort() override { ++aborts; }
};
const uint8_t kSig[72] = {1};
const uint8_t kBytes[8] = {0, 1, 2, 3, 4, 5, 6, 7};
Result start(UpdateSession& s, uint32_t size = 8) { return s.begin(size, kSig, 70, false, false, 4.0f, true); }
#define EXPECT_RESULT(want, got) TEST_ASSERT_EQUAL_INT(static_cast<int>(Result::want), static_cast<int>(got))
}  // namespace

void refusals_in_order() {
  FakeSink sink;
  UpdateSession s(sink);
  EXPECT_RESULT(kRecording, s.begin(8, kSig, 70, true, true, 3.0f, true));
  EXPECT_RESULT(kDataHeld, s.begin(8, kSig, 70, false, true, 3.0f, true));
  EXPECT_RESULT(kLowBattery, s.begin(8, kSig, 70, false, false, 3.59f, true));
  TEST_ASSERT_EQUAL_INT(0, sink.begins);
  EXPECT_RESULT(kOk, s.begin(8, kSig, 70, false, false, 3.60f, true));
  s.abort();
  EXPECT_RESULT(kOk, s.begin(8, kSig, 70, false, false, 0.0f, false));
}

void bad_size_and_signature_length() {
  FakeSink sink;
  UpdateSession s(sink);
  EXPECT_RESULT(kBadSize, start(s, 0));
  EXPECT_RESULT(kBadSize, start(s, 0x200001));
  EXPECT_RESULT(kInvalid, s.begin(8, kSig, 0, false, false, 4.0f, true));
  EXPECT_RESULT(kInvalid, s.begin(8, kSig, 73, false, false, 4.0f, true));
}

void gaps_repeats_and_overrun() {
  FakeSink sink;
  UpdateSession s(sink);
  EXPECT_RESULT(kInvalid, s.data(0, kBytes, 4));  // nothing begun
  start(s);
  EXPECT_RESULT(kOk, s.data(0, kBytes, 4));
  EXPECT_RESULT(kBadOffset, s.data(6, kBytes, 2));
  TEST_ASSERT_EQUAL_UINT32(4, s.received());
  EXPECT_RESULT(kOk, s.data(0, kBytes, 4));  // repeat ignored
  TEST_ASSERT_EQUAL_size_t(4, sink.bytes.size());
  EXPECT_RESULT(kBadSize, s.data(4, kBytes, 5));
}

void end_checks_size_and_signature() {
  FakeSink sink;
  UpdateSession s(sink);
  start(s);
  s.data(0, kBytes, 4);
  EXPECT_RESULT(kBadSize, s.end());
  s.data(4, kBytes + 4, 4);
  sink.signatureOk = false;
  EXPECT_RESULT(kBadSignature, s.end());
  TEST_ASSERT_EQUAL_INT(0, sink.commits);
  TEST_ASSERT_EQUAL_INT(1, sink.aborts);
  TEST_ASSERT_FALSE(s.active());
  sink.signatureOk = true;
  start(s);
  TEST_ASSERT_EQUAL_UINT32(0, s.received());
  s.data(0, kBytes, 8);
  EXPECT_RESULT(kOk, s.end());
  TEST_ASSERT_EQUAL_INT(1, sink.commits);
}

void write_failure_aborts() {
  FakeSink sink;
  UpdateSession s(sink);
  start(s);
  sink.writeOk = false;
  EXPECT_RESULT(kFlashError, s.data(0, kBytes, 4));
  TEST_ASSERT_FALSE(s.active());
  TEST_ASSERT_EQUAL_INT(1, sink.aborts);
}

void frames_are_parsed_and_encoded() {
  const uint8_t beginFrame[] = {0x01, 0x10, 0x20, 0x00, 0x00, 0x2A, 0x01, 0x00, 0x00, 2, 0xAA, 0xBB};
  Control c;
  TEST_ASSERT_TRUE(parseControl(beginFrame, sizeof(beginFrame), c));
  TEST_ASSERT_EQUAL_UINT32(0x2010, c.size);
  TEST_ASSERT_EQUAL_UINT32(298, c.version);
  TEST_ASSERT_EQUAL_size_t(2, c.sigLen);
  TEST_ASSERT_EQUAL_UINT8(0xBB, c.sig[1]);
  TEST_ASSERT_FALSE(parseControl(beginFrame, sizeof(beginFrame) - 1, c));  // truncated signature
  const uint8_t confirm[] = {0x04};
  TEST_ASSERT_TRUE(parseControl(confirm, 1, c));
  const uint8_t unknown[] = {0x09};
  TEST_ASSERT_FALSE(parseControl(unknown, 1, c));
  uint8_t ack[kAckSize];
  encodeAck(kDataAck, Result::kBadOffset, 0x01020304, ack);
  const uint8_t want[] = {0x90, 5, 4, 3, 2, 1};
  TEST_ASSERT_EQUAL_UINT8_ARRAY(want, ack, 6);
}

void older_build_is_refused() {
  FakeSink sink;
  UpdateSession s(sink);
  EXPECT_RESULT(kOldBuild, s.begin(8, kSig, 70, false, false, 4.0f, true, 41, 42));
  TEST_ASSERT_EQUAL_INT(0, sink.begins);
  EXPECT_RESULT(kOk, s.begin(8, kSig, 70, false, false, 4.0f, true, 42, 42));  // reinstall
  EXPECT_RESULT(kOk, s.begin(8, kSig, 70, false, false, 4.0f, true, 43, 42));
  TEST_ASSERT_EQUAL_UINT32(43, sink.version);  // the sink hashes the number that was signed
}

void trial_only_for_a_bluetooth_install() {
  using openski::update::TrialAction;
  using openski::update::trialAction;
  TEST_ASSERT_TRUE(trialAction(true, false) == TrialAction::kMarkValid);  // PC upload: accept at once
  TEST_ASSERT_TRUE(trialAction(true, true) == TrialAction::kHoldTrial);
  TEST_ASSERT_TRUE(trialAction(false, true) == TrialAction::kClearFlag);  // it rolled back
  TEST_ASSERT_TRUE(trialAction(false, false) == TrialAction::kNone);
}

void no_new_transfer_while_on_trial() {
  FakeSink sink;
  UpdateSession s(sink);
  // Writing the spare slot now would destroy the version the boot rolls back to.
  EXPECT_RESULT(kOnTrial, s.begin(8, kSig, 70, false, false, 4.0f, true, 1, 0, true));
  TEST_ASSERT_EQUAL_INT(0, sink.begins);
}

void a_silent_transfer_expires() {
  FakeSink sink;
  UpdateSession s(sink);
  TEST_ASSERT_FALSE(s.expired(999999, 60000));  // nothing running
  start(s);
  s.touch(1000);
  TEST_ASSERT_FALSE(s.expired(60999, 60000));
  TEST_ASSERT_TRUE(s.expired(61000, 60000));
}

void a_repeated_end_after_success_stays_ok() {
  FakeSink sink;
  UpdateSession s(sink);
  start(s);
  const uint8_t bytes[8]{};
  s.data(0, bytes, sizeof(bytes));
  EXPECT_RESULT(kOk, s.end());
  EXPECT_RESULT(kOk, s.end());  // not a failure: the caller would undo the trial mark
  EXPECT_RESULT(kOnTrial, s.begin(8, kSig, 70, false, false, 4.0f, true));  // the committed slot is left alone
}

void a_board_with_no_cell_is_not_a_flat_one() {
  FakeSink sink;
  UpdateSession s(sink);
  // On mains with nothing on the sense pin it reads a fraction of a volt.
  EXPECT_RESULT(kOk, s.begin(8, kSig, 70, false, false, 0.18f, true));
  EXPECT_RESULT(kLowBattery, s.begin(8, kSig, 70, false, false, 3.4f, true));
}

int main(int, char**) {
  UNITY_BEGIN();
  RUN_TEST(absent_phone_reverts_after_limit);
  RUN_TEST(connection_recording_or_diagnostics_restarts_the_count);
  RUN_TEST(count_survives_clock_rollover);
  RUN_TEST(refusals_in_order);
  RUN_TEST(bad_size_and_signature_length);
  RUN_TEST(gaps_repeats_and_overrun);
  RUN_TEST(end_checks_size_and_signature);
  RUN_TEST(write_failure_aborts);
  RUN_TEST(frames_are_parsed_and_encoded);
  RUN_TEST(older_build_is_refused);
  RUN_TEST(trial_only_for_a_bluetooth_install);
  RUN_TEST(no_new_transfer_while_on_trial);
  RUN_TEST(a_silent_transfer_expires);
  RUN_TEST(a_repeated_end_after_success_stays_ok);
  RUN_TEST(a_board_with_no_cell_is_not_a_flat_one);
  return UNITY_END();
}
