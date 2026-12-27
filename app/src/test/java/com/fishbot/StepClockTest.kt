package com.fishbot

import com.fishbot.record.StepClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pause he left at teach time is waited out before a step's clock starts, so a slow load is not
 * read as a step that failed and a wrong-screen run does not idle a constant per step.
 */
class StepClockTest {

    @Test
    fun aRecordedPauseIsNotCountedAsTimeout() {
        // He waited 4 seconds between the last tap and this press, and the step's own timeout is 12.
        val lastTap = 1_000L
        val reached = 2_000L
        val started = StepClock.startsAt(reached, lastTap, 4_000)
        assertEquals(5_000L, started)
        // Twelve seconds from the previous tap is eight seconds of this step's own clock: not out.
        assertFalse(StepClock.expired(13_000L, started, 12_000L))
        // Sixteen seconds from the previous tap is the full twelve: out, exactly there and not before.
        assertFalse(StepClock.expired(16_999L, started, 12_000L))
        assertTrue(StepClock.expired(17_000L, started, 12_000L))
    }

    @Test
    fun aStepWithNoRecordedPauseStartsAtOnce() {
        // Every step taught before pauses were recorded, and the first step of an event, behave
        // exactly as they did: the clock starts on the frame the step is reached.
        assertEquals(2_000L, StepClock.startsAt(2_000L, 1_000L, 0))
        assertEquals(2_000L, StepClock.startsAt(2_000L, 0L, 4_000))
        assertTrue(StepClock.expired(14_000L, 2_000L, 12_000L))
        assertFalse(StepClock.expired(13_999L, 2_000L, 12_000L))
    }

    @Test
    fun aStepReachedLongAfterTheLastTapDoesNotWaitAgain() {
        // A step reached a minute after the previous tap has already waited far longer than the pause.
        val started = StepClock.startsAt(61_000L, 1_000L, 4_000)
        assertEquals(61_000L, started)
    }

    @Test
    fun theClockNeverRunsBackwardsWhileThePausePasses() {
        // The ledger line must not read a negative wait, and a clock that has not started is not out.
        assertEquals(0L, StepClock.elapsed(3_000L, 5_000L))
        assertFalse(StepClock.expired(3_000L, 5_000L, 12_000L))
        assertEquals(0L, StepClock.elapsed(5_000L, 0L))
        assertFalse(StepClock.expired(5_000L, 0L, 12_000L))
    }
}
