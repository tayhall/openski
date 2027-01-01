package com.openski.android

/** Whether an unfinished recording stops a boot being updated. */
object UpdateRecoveryRule {
    fun blocks(copying: Boolean, paused: Boolean, pending: Boolean, bootHasCapture: Boolean): Boolean =
        copying || (pending && (paused || bootHasCapture))
}
