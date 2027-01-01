package com.openski.android

import org.junit.Assert.*
import org.junit.Test

class FirmwareSenderTest {
    private val control = mutableListOf<ByteArray>()
    private val blocks = mutableListOf<Int>()   // offsets sent
    private val image = ByteArray(1000) { it.toByte() }
    private val sender = FirmwareSender(image, ByteArray(70), 42, 10, object : UpdateTransport {
        override fun control(bytes: ByteArray) { control += bytes }
        override fun data(bytes: ByteArray) { blocks += bytes[0].toInt().and(255) + bytes[1].toInt().and(255) * 256 }
    })
    private fun begun() { sender.start(); sender.onAck(UpdateAck(0x81, 0, 0)) }
    private fun info(build: Long, trial: Boolean) = BootInfo("xiao-boot", "x", build, trial, 0)

    @Test fun sendsAWindowOf16ThenWaits() {
        begun()
        assertEquals((0 until 16).map { it * 10 }, blocks)
        blocks.clear()
        sender.onAck(UpdateAck(0x90, 0, 160))
        assertEquals(160, blocks.first())
        assertEquals(16, blocks.size)
        assertEquals(16, sender.progress)
    }

    @Test fun aGapRewindsAndLastAckSendsEnd() {
        begun(); blocks.clear()
        sender.onAck(UpdateAck(0x90, 5, 50))
        assertEquals(50, blocks.first())
        sender.onAck(UpdateAck(0x90, 0, 1000))
        assertArrayEquals(UpdateProtocol.end(), control.last())
        sender.onAck(UpdateAck(0x82, 0, 1000))
        assertEquals(SendState.REBOOTING, sender.state)
    }

    @Test fun refusalsArePlainSentences() {
        for ((code, words) in listOf(1 to "recording", 2 to "Recover the recording on this boot first", 3 to "Charge the boot", 6 to "not signed", 9 to "newer")) {
            val s = FirmwareSender(image, ByteArray(70), 42, 10, object : UpdateTransport {
                override fun control(bytes: ByteArray) {}
                override fun data(bytes: ByteArray) {}
            })
            s.start(); s.onAck(UpdateAck(0x81, code, 0))
            assertEquals(SendState.FAILED, s.state)
            assertTrue("$code: ${s.error}", s.error!!.contains(words))
        }
    }

    @Test fun rewindsWithoutProgressGiveUp() {
        begun()
        repeat(19) { sender.onAck(UpdateAck(0x90, 5, 0)) }
        assertEquals(SendState.SENDING, sender.state)
        sender.onAck(UpdateAck(0x90, 5, 0))
        assertEquals(SendState.FAILED, sender.state)
    }

    @Test fun silenceResendsThenFails() {
        begun(); blocks.clear()
        sender.onIdle()
        assertEquals(0, blocks.first())
        repeat(5) { sender.onIdle() }
        assertEquals(SendState.FAILED, sender.state)
    }

    @Test fun newBuildOnTrialIsConfirmed() {
        rebooting()
        sender.onBootInfo(info(42, true))
        assertArrayEquals(UpdateProtocol.confirm(), control.last())
        sender.onAck(UpdateAck(0x84, 0, 0))
        assertEquals(SendState.DONE, sender.state)
    }

    @Test fun oldBuildAfterRestartMeansItRolledBack() {
        rebooting()
        sender.onBootInfo(info(41, false))
        assertEquals(SendState.FAILED, sender.state)
        assertTrue(sender.error!!.contains("went back to the previous version"))
    }

    @Test fun aDroppedLinkFailsASendButNotARestart() {
        begun(); sender.onDisconnected()
        assertEquals(SendState.FAILED, sender.state)
        assertTrue(sender.error!!.contains("keeps its old version"))
    }

    @Test fun aDropWhileConfirmingConfirmsAgainAfterReconnect() {
        rebooting(); sender.onBootInfo(info(42, true))
        sender.onDisconnected()
        assertEquals(SendState.REBOOTING, sender.state)
    }

    @Test fun aConfirmationRefusedTooSoonIsAskedAgain() {
        rebooting(); sender.onBootInfo(info(42, true))
        sender.onAck(UpdateAck(0x84, 8, 0))
        assertEquals(SendState.CONFIRMING, sender.state)
        control.clear(); sender.onIdle()
        assertArrayEquals(UpdateProtocol.confirm(), control.single())
    }

    @Test fun aDropAfterEndWaitsToSeeWhatTheBootRuns() {
        begun(); sender.onAck(UpdateAck(0x90, 0, 1000))   // end sent, its acknowledgement never arrives
        sender.onDisconnected()
        assertEquals(SendState.REBOOTING, sender.state)
    }

    @Test fun anAlreadyAcceptedNewBuildIsDone() {
        rebooting(); sender.onBootInfo(info(42, true))
        sender.onBootInfo(info(42, false))   // the confirmation's acknowledgement was lost
        assertEquals(SendState.DONE, sender.state)
    }

    @Test fun aLateSightOfTheNewBuildClearsTheError() {
        rebooting(); sender.fail("The boot has not come back.")
        sender.onBootInfo(info(42, false))
        assertEquals(SendState.DONE, sender.state)
        assertNull(sender.error)
    }

    @Test fun givingUpTellsTheBootToStop() {
        begun(); control.clear()
        repeat(6) { sender.onIdle() }
        assertArrayEquals(UpdateProtocol.abort(), control.last())
    }

    private fun rebooting() { begun(); sender.onAck(UpdateAck(0x90, 0, 1000)); sender.onAck(UpdateAck(0x82, 0, 1000)) }

    // A boot with no sensor readings never counts as streaming.

    @Test fun anAcceptedNewBuildIsDoneEvenWithNoSensor() {
        rebooting()
        sender.onBootInfo(info(42, false), sensorStreaming = false)
        assertEquals(SendState.DONE, sender.state)
    }

    @Test fun aLaterReportClearsTheNotComeBackErrorWithNoSensor() {
        rebooting()
        sender.timeOut()
        sender.onBootInfo(info(42, false), sensorStreaming = false)
        assertEquals(SendState.DONE, sender.state)
        assertNull(sender.error)
    }

    @Test fun aTrialWithNoSensorIsNotConfirmedAndSaysWhy() {
        rebooting()
        control.clear()
        sender.onBootInfo(info(42, true), sensorStreaming = false)
        assertTrue(control.isEmpty())
        sender.timeOut()
        assertTrue(sender.error!!, sender.error!!.contains("no sensor readings"))
    }

    @Test fun oldBuildWithNoSensorCountsOnlyOnceTheLinkHasDropped() {
        rebooting()
        sender.onBootInfo(info(41, false), sensorStreaming = false)
        assertEquals(SendState.REBOOTING, sender.state)
        sender.onDisconnected()
        sender.onBootInfo(info(41, false), sensorStreaming = false)
        assertTrue(sender.error!!.contains("went back"))
    }
}
