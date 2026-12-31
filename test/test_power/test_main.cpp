#include <unity.h>

#include "DozePolicy.h"

using openski::power::DozeInputs;
using openski::power::shouldDoze;

void setUp() {}
void tearDown() {}

void test_diagnostics_stays_awake() { TEST_ASSERT_FALSE(shouldDoze(DozeInputs{})); }

void test_on_snow_mode_dozes() {
  DozeInputs in{};
  in.production = true;
  TEST_ASSERT_TRUE(shouldDoze(in));
}

void test_a_bench_request_dozes_without_on_snow_mode() {
  DozeInputs in{};
  in.benchRequest = true;
  TEST_ASSERT_TRUE(shouldDoze(in));
}

void test_transfers_and_trials_stay_awake() {
  for (int which = 0; which < 3; ++which) {
    DozeInputs in{};
    in.production = in.benchRequest = true;
    (which == 0 ? in.downloading : which == 1 ? in.updating : in.onTrial) = true;
    TEST_ASSERT_FALSE(shouldDoze(in));
  }
}

int main(int, char**) {
  UNITY_BEGIN();
  RUN_TEST(test_diagnostics_stays_awake);
  RUN_TEST(test_on_snow_mode_dozes);
  RUN_TEST(test_a_bench_request_dozes_without_on_snow_mode);
  RUN_TEST(test_transfers_and_trials_stay_awake);
  return UNITY_END();
}
