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
    fun aTeachWithNoCaptureBehindItIsStillCancelled() {
        // The session that fell back to no images has no capture service at all: it records from the
        // accessibility service's own screenshots, so activeService is null and there is no projection
        // to spare. Nothing else ends it - its ceiling is checked in onFrame, and the frames came from
        // the service that just died - so it stayed «بيسجّل» for ever and refused every later teach.
        assertEquals(Action.CANCEL_TEACH, AccessibilityLost.decideWithoutCapture(teachLive = true))
    }

    @Test
    fun noCaptureAndNoTeachDecidesNothing() {
        assertEquals(Action.NOTHING, AccessibilityLost.decideWithoutCapture(teachLive = false))
    }

    @Test
    fun aTeachIsCancelledEvenWithTheCaptureNotRunning() {
        // A teach is not the capture: it records from the accessibility service's own screenshots, so it can be live
        // with no capture service running. Asked after the capture test, it was left live with no service object at
        // all - a session that said it was recording with no taps and no frames behind it, and every later teach
        // refused ALREADY_RECORDING with nothing on screen saying why.
        assertEquals(Action.CANCEL_TEACH, AccessibilityLost.decide(false, teachLive = true, runLive = false))
        assertEquals(
            Action.CANCEL_TEACH_AND_END_RUN,
            AccessibilityLost.decide(false, teachLive = true, runLive = true)
        )
    }

    @Test
    fun nothingIsDecidedWhenNothingIsLive() {
        // And the capture is still left alone when nothing is live: a service he switched off and on must not cost
        // him the projection consent again.
        assertEquals(Action.NOTHING, AccessibilityLost.decide(false, teachLive = false, runLive = false))
        assertEquals(Action.NOTHING, AccessibilityLost.decide(false, teachLive = false, runLive = true))
    }
}
