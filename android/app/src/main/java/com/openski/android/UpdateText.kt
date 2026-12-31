package com.openski.android

/** The wording of the Updates screen: always by build number, so two versions can be told apart at a glance.
 *  A boot flashed from a PC reports 0; an app built on a PC has version code 1. */
object UpdateText {
    fun build(number: Long) = if (number <= 1) "a build made on the PC" else "Build $number"

    fun appNow(installed: Long) = "Phone app now: ${build(installed)}"

    fun appButton(installed: Long, available: Long?) = when {
        available == null -> "Get the latest build first"
        available > installed -> "Install app ${build(available)}"
        else -> "App is up to date (${build(installed)})"
    }

    fun bootLines(has: Long, available: Long?) = when {
        available != null && has == available -> "Has: ${build(has)} (up to date)"
        else -> "Has: ${build(has)}\nDownloaded: ${available?.let(::build) ?: "nothing yet"}"
    }

    fun bootButton(name: String, has: Long?, available: Long?) =
        if (has != null && available != null && available > has) "Install ${build(available)} on ${name.lowercase()}"
        else "$name: nothing to install"
}
