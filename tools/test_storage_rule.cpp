// Host test for when a boot may wipe its recording store (lib/Transfer/src/StorageRule.h).
//   g++ -std=gnu++17 -Ilib/Transfer/src tools/test_storage_rule.cpp
#include <cassert>
#include <cstdio>

#include "StorageRule.h"

using openski::transfer::mayFormatStorage;

int main() {
  assert(mayFormatStorage(false, 0));    // a new board has nothing to lose
  assert(!mayFormatStorage(true, 0));
  assert(!mayFormatStorage(true, 2));    // it may hold a run that has not been copied
  assert(mayFormatStorage(true, 3));     // switched off and on three times: recording again matters more
  std::puts("storage rule ok");
  return 0;
}
