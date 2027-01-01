package com.openski.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BootsHubTest {
    private fun boot(side: String = "L", paired: Boolean = true, connected: Boolean = true, ski: Boolean? = false,
                     zeroed: Boolean = false, build: Long? = 12, silent: Boolean = false) =
        HubBoot(side, paired, connected, ski, zeroed, build, silent)

    @Test fun eachBootSaysWhereItStands() {
        assertEquals("○ Not paired", BootsHub.line(boot(paired = false, connected = false)))
        assertEquals("○ Not connected", BootsHub.line(boot(connected = false)))
        assertEquals("● Connected · Setup mode · not zeroed · Build 12", BootsHub.line(boot()))
        assertEquals("● Connected · Ski mode · zeroed ✓ · Build 12", BootsHub.line(boot(ski = true, zeroed = true)))
        assertEquals("● Connected · not zeroed", BootsHub.line(boot(ski = null, build = null)))
    }

    @Test fun aSilentSensorIsCalledOutOnlyInSetupMode() {
        assertTrue(BootsHub.line(boot(silent = true)).endsWith("\nNo sensor readings"))
        // Ski mode turns the raw stream off, so silence means nothing there.
        assertEquals(false, BootsHub.line(boot(ski = true, silent = true)).contains("No sensor"))
    }

    @Test fun aModeIsMarkedOnlyWhenEveryConnectedBootReportsIt() {
        val ski = BootsHub.controls(listOf(boot(ski = true), boot("R", connected = false)))
        assertEquals(true, ski.skiOn)
        assertEquals(false, ski.setupOn)
        val mixed = BootsHub.controls(listOf(boot(ski = true), boot("R", ski = false)))
        assertEquals(false, mixed.skiOn)
        assertEquals(false, mixed.setupOn)
    }

    @Test fun zeroIsMarkedOnlyWhenEveryConnectedBootIsZeroed() {
        assertEquals(true, BootsHub.controls(listOf(boot(zeroed = true))).zeroed)
        assertEquals(false, BootsHub.controls(listOf(boot(zeroed = true), boot("R"))).zeroed)
        assertEquals(false, BootsHub.controls(emptyList()).zeroed)
    }

    @Test fun connectIsOfferedWhileAPairedBootIsMissing() {
        assertEquals("Connect boots", BootsHub.controls(listOf(boot(), boot("R", connected = false))).connect)
        assertEquals(null, BootsHub.controls(listOf(boot(), boot("R"))).connect)
        assertEquals("Set up boots", BootsHub.controls(listOf(boot(paired = false, connected = false))).connect)
    }

    @Test fun anEmptySearchExplainsThatConnectedBootsDoNotShow() {
        assertEquals("No sensors found. Keep them powered and nearby, then search again.", BootsHub.noneFound(0))
        assertEquals("1 boot is already connected, so a search does not list it.", BootsHub.noneFound(1))
        assertEquals("Both boots are already connected, so a search does not list them.", BootsHub.noneFound(2))
    }
}
