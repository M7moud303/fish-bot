package com.fishbot

import com.fishbot.record.ModeGate
import com.fishbot.record.StopWhy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Seven of the twenty-one modes are not solo, and a bad replay in one of them costs other people.
 * The autopilot never takes them on its own, and a mode outside its window is skipped without the
 * mode being blamed for it.
 */
class ModeGateTest {

    @Test
    fun aGuildModeIsNeverTakenOnItsOwn() {
        assertEquals(StopWhy.NEEDS_GUILD, ModeGate.refuses(ModeGate.GUILD, windowOpen = true))
        assertFalse(ModeGate.takesItOnItsOwn(ModeGate.GUILD, windowOpen = true))
    }

    @Test
    fun aModeThatNeedsATeamIsNeverTakenOnItsOwn() {
        assertEquals(StopWhy.NEEDS_PARTY, ModeGate.refuses(ModeGate.PARTY, windowOpen = true))
        assertFalse(ModeGate.takesItOnItsOwn(ModeGate.PARTY, windowOpen = true))
    }

    @Test
    fun aSoloModeInsideItsWindowIsTaken() {
        assertNull(ModeGate.refuses(ModeGate.SOLO, windowOpen = true))
        // Blank is solo: the catalogue only marks the modes that are not, so the other fourteen carry
        // nothing here and must keep running exactly as they do today.
        assertNull(ModeGate.refuses("", windowOpen = true))
        assertTrue(ModeGate.takesItOnItsOwn("", windowOpen = true))
    }

    @Test
    fun aWordNobodyRecognisesNeedsPeople() {
        // A wrong guess in this direction costs him a mode he can start himself. The other direction
        // costs his guild a run.
        assertEquals(StopWhy.NEEDS_PARTY, ModeGate.refuses("co-op", windowOpen = true))
        assertEquals(StopWhy.NEEDS_GUILD, ModeGate.refuses(" Guild ", windowOpen = true))
    }

    @Test
    fun aModeOutsideItsWindowIsSkippedAndNotBlamed() {
        assertEquals(StopWhy.OUT_OF_WINDOW, ModeGate.refuses(ModeGate.SOLO, windowOpen = false))
        assertFalse(ModeGate.takesItOnItsOwn(ModeGate.SOLO, windowOpen = false))
        // The stop says what to do and does not mark the mode for review: a closed window is not a
        // broken mode.
        assertFalse(StopWhy.OUT_OF_WINDOW.blamesTheEvent)
        assertFalse(StopWhy.NEEDS_GUILD.blamesTheEvent)
        assertFalse(StopWhy.NEEDS_PARTY.blamesTheEvent)
    }

    @Test
    fun aWindowIsOpenBetweenItsOwnHours() {
        // 20:00 to 22:00.
        assertFalse(ModeGate.windowOpen(19 * 60 + 59, 20 * 60, 22 * 60))
        assertTrue(ModeGate.windowOpen(20 * 60, 20 * 60, 22 * 60))
        assertTrue(ModeGate.windowOpen(21 * 60 + 30, 20 * 60, 22 * 60))
        // The end is exclusive: at 22:00 it is shut.
        assertFalse(ModeGate.windowOpen(22 * 60, 20 * 60, 22 * 60))
    }

    @Test
    fun aWindowThatCrossesMidnightIsOpenOnBothSidesOfIt() {
        // 23:00 to 01:00.
        assertTrue(ModeGate.windowOpen(23 * 60, 23 * 60, 60))
        assertTrue(ModeGate.windowOpen(23 * 60 + 59, 23 * 60, 60))
        assertTrue(ModeGate.windowOpen(0, 23 * 60, 60))
        assertTrue(ModeGate.windowOpen(59, 23 * 60, 60))
        assertFalse(ModeGate.windowOpen(60, 23 * 60, 60))
        assertFalse(ModeGate.windowOpen(12 * 60, 23 * 60, 60))
    }

    @Test
    fun aModeWithNoWindowIsAlwaysOpen() {
        assertTrue(ModeGate.windowOpen(3 * 60, 0, 0))
        assertTrue(ModeGate.windowOpen(15 * 60, 0, 0))
    }
}
