package com.fishbot

import com.fishbot.record.AccessibilityLost
import com.fishbot.record.AccessibilityLost.Action
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What the app ends when the service that presses for it goes away.
 *
 * The decision is pure so it can be pinned here: the service holds the objects, this holds the
 * answer. The half this does not cover is the wiring - that onDestroy calls it, and that a real run
 * ends with the line in the ledger - which needs a phone.
 */
class AccessibilityLostTest {

    @Test
    fun aLiveRunEnds() {
        assertEquals(Action.END_RUN, AccessibilityLost.decide(true, teachLive = false, runLive = true))
    }

    @Test
    fun aLiveTeachIsCancelledAndTheCaptureStays() {
        // No run behind it: nothing is being pressed, so the capture and its projection consent stay.
        assertEquals(
            Action.CANCEL_TEACH,
            AccessibilityLost.decide(true, teachLive = true, runLive = false)
        )
    }

    @Test
    fun aTeachAndARunEndTogether() {
        assertEquals(
            Action.CANCEL_TEACH_AND_END_RUN,
            AccessibilityLost.decide(true, teachLive = true, runLive = true)
        )
    }

    @Test
    fun aPlainCaptureIsLeftAlone() {
        assertEquals(
            Action.NOTHING,
            AccessibilityLost.decide(true, teachLive = false, runLive = false)
        )
    }

    @Test
    fun nothingIsDecidedWhenNothingIsRunning() {
        assertEquals(
            Action.NOTHING,
            AccessibilityLost.decide(false, teachLive = true, runLive = true)
        )
    }
}
