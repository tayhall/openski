package com.openski.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashEraseRuleTest {
    @Test fun anEmptyBootAfterACheckedCopyWasErasedNotLost() {
        // The erase worked but its reply came too late, so the capture had already gone back to "pending".
        assertEquals("erased", FlashEraseRule.stateWhenBootIsEmpty("pending", hasCheckedCopy = true))
        assertEquals("erased", FlashEraseRule.stateWhenBootIsEmpty("verified", hasCheckedCopy = false))
    }

    @Test fun anEmptyBootWithNoCheckedCopyIsALoss() {
        assertEquals("lost", FlashEraseRule.stateWhenBootIsEmpty("pending", hasCheckedCopy = false))
    }

    @Test fun erasingALongRecordingIsAllowedMuchLongerThanOtherCommands() {
        assertTrue(FlashEraseRule.replyTimeoutMs(RecorderCommand.ERASE) >= 90_000)
        assertEquals(10_000L, FlashEraseRule.replyTimeoutMs(RecorderCommand.INFO))
    }
}
