package com.openski.android

/** Why a boot update stops runs and recordings, in words for the skier, or null when nothing does. */
object UpdateBlock {
    /**
     * [onTrial] is what each boot last reported. It only counts while the app still holds a link to that boot
     * ([linked]): the app closes links itself without telling the updater, and a report from a closed link says nothing
     * about now. A transfer counts until it ends, since a restarting boot has no link.
     */
    fun reason(transfers: Map<String, SendState>, onTrial: Set<String>, linked: Set<String>): String? {
        fun name(side: String) = if (side == "L") "left" else "right"
        transfers.entries.firstOrNull { it.value != SendState.DONE && it.value != SendState.FAILED }
            ?.let { return "An update is going to the ${name(it.key)} boot. Wait for it to finish." }
        val side = onTrial.firstOrNull { it in linked } ?: return null
        return "The ${name(side)} boot is still testing its new software, so it cannot record yet. It has to be reading " +
            "its sensor to finish. Switching it off and on goes back to the old version."
    }

    /** As [reason], for a run: one boot is enough, so a trial holds a run up only when no other boot is linked. */
    fun runReason(transfers: Map<String, SendState>, onTrial: Set<String>, linked: Set<String>): String? =
        reason(transfers, if (linked.any { it !in onTrial }) emptySet() else onTrial, linked)
}
