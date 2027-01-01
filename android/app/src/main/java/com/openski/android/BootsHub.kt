package com.openski.android

/** What is known about one boot. [ski] is its reported mode, null until it says. [silent] means no live samples. */
data class HubBoot(val side: String, val paired: Boolean, val connected: Boolean, val ski: Boolean?, val zeroed: Boolean,
    val build: Long?, val silent: Boolean)

data class HubControls(val connect: String?, val anyConnected: Boolean, val zeroed: Boolean, val skiOn: Boolean, val setupOn: Boolean)

/** The wording and button states of the Boots tab, the one place the boots are run from. */
object BootsHub {
    fun line(boot: HubBoot): String = when {
        !boot.paired -> "○ Not paired"
        !boot.connected -> "○ Not connected"
        else -> listOfNotNull("● Connected", boot.ski?.let { if (it) "Ski mode" else "Setup mode" },
            if (boot.zeroed) "zeroed ✓" else "not zeroed", boot.build?.let(UpdateText::build)).joinToString(" · ") +
            if (boot.silent && boot.ski != true) "\nNo sensor readings" else ""
    }

    fun controls(boots: List<HubBoot>): HubControls {
        val connected = boots.filter { it.connected }
        val any = connected.isNotEmpty()
        return HubControls(
            connect = when {
                boots.none { it.paired } -> "Set up boots"
                boots.any { it.paired && !it.connected } -> "Connect boots"
                else -> null
            },
            anyConnected = any,
            zeroed = any && connected.all { it.zeroed },
            skiOn = any && connected.all { it.ski == true },
            setupOn = any && connected.all { it.ski == false })
    }

    fun noneFound(connected: Int) = when (connected) {
        0 -> "No sensors found. Keep them powered and nearby, then search again."
        1 -> "1 boot is already connected, so a search does not list it."
        else -> "Both boots are already connected, so a search does not list them."
    }
}
