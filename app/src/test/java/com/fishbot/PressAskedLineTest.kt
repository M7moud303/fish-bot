package com.fishbot

import com.fishbot.record.pressAskedLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The line a stopped run writes about its own presses.
 *
 * The two numbers were already in memory and read by nobody: what the run asked the phone to do, and
 * what actually left it. A run that counted presses and dispatched none - a gesture the system would
 * not take, a service that went away between the gate and the call - used to leave a log that reads
 * exactly like a run that pressed and changed nothing, which is the question the log is read for.
 */
class PressAskedLineTest {

    @Test
    fun aRunThatPressedNothingSaysNothing() {
        assertEquals("no press, nothing to explain", "", pressAskedLine(0, 0))
        assertEquals("a negative ask is not a sentence either", "", pressAskedLine(-3, -3))
    }

    @Test
    fun theLineCarriesBothNumbers() {
        val line = pressAskedLine(12, 11)
        assertTrue("the presses it asked for: $line", line.contains("12"))
        assertTrue("the gestures that left: $line", line.contains("11"))
    }

    @Test
    fun aCounterThatWentBackwardsIsClamped() {
        val line = pressAskedLine(5, -2)
        assertTrue("never a negative count: $line", line.contains("0"))
        assertTrue("and never the minus sign: $line", !line.contains("-"))
    }
}
