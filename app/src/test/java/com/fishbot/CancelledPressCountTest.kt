package com.fishbot

import com.fishbot.record.pressesAfter
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The press count after the phone says it cancelled the gesture.
 *
 * The defect this pins: a cancelled press stayed in the count that decides `done` on the event's ledger
 * line and whether the event counted as a success at all - so a run whose every press the phone
 * cancelled reported the stage as played and credited the row, while the game saw nothing.
 */
class CancelledPressCountTest {

    @Test
    fun aCancelledPressComesOffTheCount() {
        assertEquals(1, pressesAfter(cancelled = true, presses = 2))
        assertEquals(0, pressesAfter(cancelled = true, presses = 1))
    }

    @Test
    fun aPressThatLeftStaysCounted() {
        assertEquals(2, pressesAfter(cancelled = false, presses = 2))
        assertEquals(0, pressesAfter(cancelled = false, presses = 0))
    }

    @Test
    fun theCountNeverGoesBelowZero() {
        assertEquals(0, pressesAfter(cancelled = true, presses = 0))
    }
}
