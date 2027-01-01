package com.openski.android

data class BootReport(val production: Boolean, val zeroed: Boolean)
data class BootButton(val text: String, val on: Boolean)

/** What the Boot sensors buttons say, from what the connected boots last reported. */
data class BootButtons(val zero: BootButton, val production: BootButton, val diagnostics: BootButton) {
    companion object {
        fun of(boots: List<BootReport>): BootButtons {
            val zeroed = boots.isNotEmpty() && boots.all { it.zeroed }
            val production = boots.isNotEmpty() && boots.all { it.production }
            val diagnostics = boots.isNotEmpty() && boots.none { it.production }
            return BootButtons(
                BootButton(if (zeroed) "✓ Zeroed · tap to zero again" else "Zero boots (stand still)", zeroed),
                BootButton(if (production) "✓ Production mode is on" else "Production mode (battery)", production),
                BootButton(if (diagnostics) "✓ Diagnostics mode is on" else "Diagnostics mode (Wi-Fi + raw)", diagnostics))
        }
    }
}
