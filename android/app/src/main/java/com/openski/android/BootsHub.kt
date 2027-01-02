package com.openski.android

/** What is known about one boot. [ski] is its reported mode, null until it says. [noSensor] means setup mode showed no live samples. */
data class HubBoot(val side: String, val paired: Boolean, val connected: Boolean, val ski: Boolean?, val zeroed: Boolean,
    val build: Long?, val noSensor: Boolean)

data class HubControls(val connect: String?, val anyConnected: Boolean, val zeroed: Boolean, val skiOn: Boolean, val setupOn: Boolean,
    val zeroedLabel: String)

/** The wording and button states of the Boots tab, the one place the boots are run from. */
object BootsHub {
    fun line(boot: HubBoot): String = when {
        !boot.paired -> "○ Not paired"
        !boot.connected -> "○ Not connected"
        else -> listOfNotNull("● Connected", boot.ski?.let { if (it) "Ski mode" else "Setup mode" },
            if (boot.zeroed) "zeroed ✓" else "not zeroed", boot.build?.let(UpdateText::build)).joinToString(" · ") +
            if (boot.noSensor) "\nNo sensor readings, so it cannot be zeroed" else ""
    }

    /** Only setup mode streams samples, so in ski mode what was last seen still stands. */
    fun noSensor(previous: Boolean, connected: Boolean, ski: Boolean?, silent: Boolean) =
        connected && if (ski == true) previous else silent

    fun controls(boots: List<HubBoot>): HubControls {
        val connected = boots.filter { it.connected }
        val any = connected.isNotEmpty()
        val zeroable = connected.filterNot { it.noSensor && !it.zeroed }
        return HubControls(
            connect = when {
                boots.none { it.paired } -> "Set up boots"
                boots.any { it.paired && !it.connected } -> "Connect boots"
                else -> null
            },
            anyConnected = any,
            zeroed = zeroable.isNotEmpty() && zeroable.all { it.zeroed },
            skiOn = any && connected.all { it.ski == true },
            setupOn = any && connected.all { it.ski == false },
            zeroedLabel = "✓ Zeroed · " + (connected.firstOrNull { it !in zeroable }
                ?.let { "${if (it.side == "L") "left" else "right"} boot has no sensor" } ?: "tap to zero again"))
    }

    fun noneFound(connected: Int) = when (connected) {
        0 -> "No sensors found. Keep them powered and nearby, then search again."
        1 -> "1 boot is already connected, so a search does not list it."
        else -> "Both boots are already connected, so a search does not list them."
    }
}
