package com.openski.android

/** Erasing a boot's recording once the phone holds a checked copy of it. */
object FlashEraseRule {
    /** The boot wipes its flash before it answers, which for a long recording takes far longer than other commands. */
    fun replyTimeoutMs(opcode: Int): Long = if (opcode == RecorderCommand.ERASE) 120_000L else 10_000L

    /**
     * The capture's state when the boot turns out to hold nothing. With a checked copy on the phone the erase simply
     * succeeded, even if its reply never arrived.
     */
    fun stateWhenBootIsEmpty(state: String, hasCheckedCopy: Boolean): String =
        if (state == "verified" || hasCheckedCopy) "erased" else "lost"
}
