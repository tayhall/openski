#include <unity.h>

#include "AbsentPhoneTimer.h"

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

int main(int, char**) {
  UNITY_BEGIN();
  RUN_TEST(absent_phone_reverts_after_limit);
  RUN_TEST(connection_recording_or_diagnostics_restarts_the_count);
  RUN_TEST(count_survives_clock_rollover);
  return UNITY_END();
}
