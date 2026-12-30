package com.fishbot

import com.fishbot.safety.TapGate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The flag that says the app's own window moved out of the way for a press.
 *
 * The defect this pins: the bubble is touchable, so a press on it never reaches the game and the tap
 * path moves it off the press first. The move repaints the region the press is aimed at, and the effect
 * reading took that as the press's own effect - a change the press never made, which is the reading that
 * tells him his row's controls have stopped answering.
 *
 * Assigned, never latched: a flag that stayed set would mark every press after it as unmeasurable and
 * the reading would go quiet for the rest of the run. Both halves are asserted here.
 */
class PressMovedWindowTest {

    @Test
    fun itIsReadOnceAndThenItIsGone() {
        TapGate.takePressMovedOurWindow()
        TapGate.notePressMovedOurWindow()
        assertTrue("the press that moved our window owns the flag", TapGate.takePressMovedOurWindow())
        assertFalse("and the next press does not inherit it", TapGate.takePressMovedOurWindow())
    }

    @Test
    fun aPressThatMovedNothingIsNotMarked() {
        TapGate.takePressMovedOurWindow()
        assertFalse(TapGate.takePressMovedOurWindow())
    }
}
