package com.openski.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateRecoveryRuleTest {
    @Test fun aPauseWithNothingToRecoverDoesNotBlockAnUpdate() {
        assertFalse(UpdateRecoveryRule.blocks(copying = false, paused = true, pending = false, bootHasCapture = false))
    }

    @Test fun aCopyInProgressBlocks() {
        assertTrue(UpdateRecoveryRule.blocks(copying = true, paused = false, pending = false, bootHasCapture = false))
    }

    @Test fun aRecordingStillOnThisBootBlocks() {
        assertTrue(UpdateRecoveryRule.blocks(copying = false, paused = false, pending = true, bootHasCapture = true))
    }

    /** While paused the boots are not asked what they hold, so anything pending counts. */
    @Test fun aPauseWithSomethingPendingBlocks() {
        assertTrue(UpdateRecoveryRule.blocks(copying = false, paused = true, pending = true, bootHasCapture = false))
    }

    @Test fun anotherBootsRecordingDoesNotBlock() {
        assertFalse(UpdateRecoveryRule.blocks(copying = false, paused = false, pending = true, bootHasCapture = false))
    }
}
