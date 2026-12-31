package com.openski.android

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateTextTest {
    @Test fun aBuildNumberOfZeroOrOneWasBuiltOnAPc() {
        assertEquals("Build 11", UpdateText.build(11))
        assertEquals("a build made on the PC", UpdateText.build(0))
    }

    @Test fun thePhoneAppLineAndButtonSayWhichBuild() {
        assertEquals("Phone app now: a build made on the PC", UpdateText.appNow(1))
        assertEquals("Phone app now: Build 11", UpdateText.appNow(11))
        assertEquals("Get the latest build first", UpdateText.appButton(installed = 9, available = null))
        assertEquals("Install app Build 11", UpdateText.appButton(installed = 9, available = 11))
        assertEquals("App is up to date (Build 11)", UpdateText.appButton(installed = 11, available = 11))
    }

    @Test fun aBootSaysWhatItHasAndWhatTheButtonWillDo() {
        assertEquals("Has: Build 9\nDownloaded: Build 11", UpdateText.bootLines(has = 9, available = 11))
        assertEquals("Has: Build 11 (up to date)", UpdateText.bootLines(has = 11, available = 11))
        assertEquals("Has: Build 9\nDownloaded: nothing yet", UpdateText.bootLines(has = 9, available = null))
        assertEquals("Install Build 11 on left boot", UpdateText.bootButton("Left boot", has = 9, available = 11))
        assertEquals("Left boot: nothing to install", UpdateText.bootButton("Left boot", has = 11, available = 11))
        assertEquals("Left boot: nothing to install", UpdateText.bootButton("Left boot", has = null, available = 11))
    }
}
