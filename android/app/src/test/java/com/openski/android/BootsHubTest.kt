package com.openski.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BootsHubTest {
    private fun boot(side: String = "L", paired: Boolean = true, connected: Boolean = true, ski: Boolean? = false,
                     zeroed: Boolean = false, build: Long? = 12, noSensor: Boolean = false) =
        HubBoot(side, paired, connected, ski, zeroed, build, noSensor)

    @Test fun eachBootSaysWhereItStands() {
        assertEquals("○ Not paired", BootsHub.line(boot(paired = false, connected = false)))
        assertEquals("○ Not connected", BootsHub.line(boot(connected = false)))
        assertEquals("● Connected · Setup mode · not zeroed · Build 12", BootsHub.line(boot()))
        assertEquals("● Connected · Ski mode · zeroed ✓ · Build 12", BootsHub.line(boot(ski = true, zeroed = true)))
        assertEquals("● Connected · not zeroed", BootsHub.line(boot(ski = null, build = null)))
    }

    @Test fun aBootWithNoSensorSaysItCannotBeZeroed() {
        val line = BootsHub.line(boot(noSensor = true))
        assertTrue(line, line.endsWith("\nNo sensor readings, so it cannot be zeroed"))
        assertTrue(BootsHub.line(boot(ski = true, noSensor = true)).contains("No sensor readings"))
    }

    // Ski mode turns the raw stream off, so only setup mode can tell whether a sensor is reading.
    @Test fun whatSetupModeShowedAboutTheSensorIsKeptThroughSkiMode() {
        assertEquals(true, BootsHub.noSensor(false, connected = true, ski = false, silent = true))
        assertEquals(false, BootsHub.noSensor(true, connected = true, ski = false, silent = false))
        assertEquals(false, BootsHub.noSensor(false, connected = true, ski = true, silent = true))
        assertEquals(true, BootsHub.noSensor(true, connected = true, ski = true, silent = true))
        assertEquals(false, BootsHub.noSensor(true, connected = false, ski = null, silent = false))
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

    @Test fun aBootWithNoSensorDoesNotHoldBackTheZeroTick() {
        assertEquals(true, BootsHub.controls(listOf(boot(zeroed = true), boot("R", noSensor = true))).zeroed)
        assertEquals(false, BootsHub.controls(listOf(boot(noSensor = true))).zeroed)
    }

    @Test fun theZeroTickNamesABootThatCouldNotBeZeroed() {
        assertEquals("✓ Zeroed · tap to zero again", BootsHub.controls(listOf(boot(zeroed = true))).zeroedLabel)
        assertEquals("✓ Zeroed · right boot has no sensor",
            BootsHub.controls(listOf(boot(zeroed = true), boot("R", noSensor = true))).zeroedLabel)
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
