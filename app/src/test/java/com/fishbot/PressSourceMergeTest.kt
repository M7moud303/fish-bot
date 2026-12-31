package com.fishbot

import com.fishbot.record.EventRecorder
import com.fishbot.record.TapSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Whether two press reports are one press or two.
 *
 * Two signals end on the recorder: the clicked node the accessibility service hears and the screen diff after the
 * finger lifts. One press of each is one press seen twice, and merging that is why the rule exists. Two presses of
 * the same signal are two presses of the same button, and merging those taught a double press as a single step - the
 * run then pressed once into a place that needs two, the game did not advance, and the next step failed, which benched
 * the row with the fault in the teaching rather than in the picture.
 *
 * Pure, so the rule is pinned without a phone; the teach itself is driven in TeachTapTest.
 */
class PressSourceMergeTest {

    private val t0 = 1_000L

    @Test
    fun twoPressesFromOneSignalAreTwoPresses() {
        assertFalse(
            "200ms apart on the same button, both from the screen diff",
            EventRecorder.samePress(t0, 400f, 700f, TapSource.DIFF, t0 + 200L, 400f, 700f, TapSource.DIFF)
        )
        assertFalse(
            "and the same for two clicks",
            EventRecorder.samePress(t0, 400f, 700f, TapSource.CLICK, t0 + 200L, 400f, 700f, TapSource.CLICK)
        )
    }

    @Test
    fun onePressSeenByBothSignalsIsOnePress() {
        assertTrue(
            "the click and the diff of one press",
            EventRecorder.samePress(t0, 400f, 700f, TapSource.CLICK, t0 + 200L, 400f, 700f, TapSource.DIFF)
        )
        assertTrue(
            "in the other order too",
            EventRecorder.samePress(t0, 400f, 700f, TapSource.DIFF, t0 + 200L, 400f, 700f, TapSource.CLICK)
        )
    }

    @Test
    fun theWindowStillMatters() {
        // Outside 250ms it is a later press whatever reported it.
        assertFalse(EventRecorder.samePress(t0, 400f, 700f, TapSource.CLICK, t0 + 300L, 400f, 700f, TapSource.DIFF))
        // And further than 60px away it is a press somewhere else.
        assertFalse(EventRecorder.samePress(t0, 400f, 700f, TapSource.CLICK, t0 + 200L, 900f, 700f, TapSource.DIFF))
    }
}
