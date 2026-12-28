package com.fishbot

import com.fishbot.ui.TeachCount
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A short teach must never read as a complete one.
 */
class TeachCountTest {

    @Test
    fun aTeachThatLostPressesSaysSo() {
        assertEquals("14 خطوة من 17 ضغطة", TeachCount.of(steps = 14, presses = 17))
    }

    @Test
    fun aCleanTeachShowsTheCountAlone() {
        assertEquals("14 خطوة", TeachCount.of(steps = 14, presses = 14))
    }

    @Test
    fun aDeliberateDoubleTapIsNotALoss() {
        // A step that tapped twice carries its own taps, so fewer steps than presses is not always a
        // loss - and the count alone is what the page shows when the totals balance.
        // «5 خطوة» was what the hand-built count produced; the shared rule says «5 خطوات», and
        // this expectation moved with it.
        assertEquals("5 خطوات", TeachCount.of(steps = 5, presses = 5))
    }

    @Test
    fun aRowWithNoPressCountShowsTheStepsItHas() {
        // Rows written before the recorder passed its count through.
        assertEquals("9 خطوات", TeachCount.of(steps = 9, presses = 0))
    }
}
