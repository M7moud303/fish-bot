package com.fishbot

import com.fishbot.capture.behindOnCost
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The window a phone is judged on while it is behind holds frames that wrote nothing.
 *
 * Being behind is what stopped the write, so those frames cost the frame work alone - and a rule that
 * compares that with the budget a *saved* frame has to fit answers a question nobody asked. On a phone
 * whose encode is the difference it answers "clear" every time, the save path opens, the next saved
 * frame goes back over the line, and the page blinks «وقفت حفظ الصور» every five seconds.
 *
 * [behindOnCost] takes the last measured save back in for exactly that state.
 */
class BehindOnCostTest {

    /** Five frames a second: a saved frame has to fit in 200ms, and the rule allows one and a half. */
    private val askedFps = 5.0

    @Test
    fun aWindowOfCheapFramesClearsOnItsOwn() {
        // 240ms of frame work, no save: under 300ms, which is what the rule would have read while the
        // save was off. This is the reading that used to open the save path.
        assertFalse(behindOnCost(List(10) { 240L }, askedFps))
    }

    @Test
    fun theSameWindowStaysBehindOnceTheSaveIsAddedBack() {
        // The same 240ms plus the 100ms encode the session measured: 340ms, over the line. A saved frame
        // here does not fit, which is the question the save path is asking.
        assertTrue(behindOnCost(List(10) { 240L }, askedFps, addPerFrame = 100L))
    }

    @Test
    fun aPhoneWithRoomForBothStillClears() {
        // 120ms of work plus a 60ms encode is 180ms against a 300ms line: nothing to hold back for.
        assertFalse(behindOnCost(List(10) { 120L }, askedFps, addPerFrame = 60L))
    }

    @Test
    fun anUnmeasuredSaveChangesNothing() {
        // A session that has not written a frame yet has no save cost to add, and 0 must be the same
        // answer as the rule without it - not a phone held behind for a number nobody took.
        assertFalse(behindOnCost(List(10) { 240L }, askedFps, addPerFrame = 0L))
        assertTrue(behindOnCost(List(10) { 400L }, askedFps, addPerFrame = 0L))
    }

    @Test
    fun fewerThanThreeSamplesIsStillNoAnswer() {
        assertFalse(behindOnCost(List(2) { 900L }, askedFps, addPerFrame = 100L))
    }
}
