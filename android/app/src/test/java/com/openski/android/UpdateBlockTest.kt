package com.openski.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateBlockTest {
    @Test fun aTrialRememberedForABootWithNoLinkBlocksNothing() {
        assertEquals(null, UpdateBlock.reason(emptyMap(), onTrial = setOf("L"), linked = setOf("R")))
    }

    @Test fun aBootOnTrialSaysSoByNameAndHowToGetOut() {
        val reason = UpdateBlock.reason(emptyMap(), setOf("L"), linked = setOf("L", "R"))!!
        assertTrue(reason, reason.startsWith("The left boot is still testing its new software"))
        assertTrue(reason, "off and on" in reason)
    }

    @Test fun aTransferBlocksEvenWhileTheBootIsRestartingWithoutALink() {
        for (state in listOf(SendState.IDLE, SendState.SENDING, SendState.REBOOTING, SendState.CONFIRMING)) {
            assertEquals("An update is going to the right boot. Wait for it to finish.",
                UpdateBlock.reason(mapOf("R" to state), emptySet(), emptySet()))
        }
    }

    @Test fun aFinishedOrFailedTransferBlocksNothing() {
        assertEquals(null, UpdateBlock.reason(mapOf("L" to SendState.DONE, "R" to SendState.FAILED), emptySet(), setOf("L", "R")))
    }
}
