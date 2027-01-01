package com.openski.android

import org.junit.Assert.assertEquals
import org.junit.Test

class BootButtonsTest {
    private fun boot(production: Boolean = false, zeroed: Boolean = false) = BootReport(production, zeroed)

    @Test fun nothingIsClaimedBeforeABootReports() {
        val view = BootButtons.of(emptyList())
        assertEquals(BootButton("Zero boots (stand still)", false), view.zero)
        assertEquals(BootButton("Production mode (battery)", false), view.production)
        assertEquals(BootButton("Diagnostics mode (Wi-Fi + raw)", false), view.diagnostics)
    }

    @Test fun theModeTheBootReportsIsMarked() {
        val on = BootButtons.of(listOf(boot(production = true)))
        assertEquals(BootButton("✓ Production mode is on", true), on.production)
        assertEquals(false, on.diagnostics.on)
        val off = BootButtons.of(listOf(boot()))
        assertEquals(BootButton("✓ Diagnostics mode is on", true), off.diagnostics)
        assertEquals(false, off.production.on)
    }

    @Test fun zeroIsMarkedOnlyWhenEveryBootIsZeroed() {
        assertEquals(BootButton("✓ Zeroed · tap to zero again", true), BootButtons.of(listOf(boot(zeroed = true))).zero)
        assertEquals(false, BootButtons.of(listOf(boot(zeroed = true), boot())).zero.on)
    }

    @Test fun bootsInDifferentModesMarkNeither() {
        val view = BootButtons.of(listOf(boot(production = true), boot()))
        assertEquals(false, view.production.on)
        assertEquals(false, view.diagnostics.on)
    }
}
