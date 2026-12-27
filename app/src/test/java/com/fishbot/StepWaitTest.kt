package com.fishbot

import com.fishbot.record.StepWait
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How long the run has been waiting for the step it is on.
 *
 * The state exists so a capture throttle can be decided on a number rather than a feeling. The one
 * behaviour that makes the number mean anything is that a wait is not restarted by the next frame
 * that misses - it is called on every missing frame, and a counter that restarted each time would
 * always read one frame.
 */
class StepWaitTest {

    @Test
    fun aWaitThatIsAlreadyRunningIsNotRestarted() {
        val wait = StepWait()
        wait.begin(1_000)
        wait.begin(1_200)
        wait.begin(1_400)
        assertEquals(1_000L, wait.since)
        assertEquals(600L, wait.ms(1_600))
    }

    @Test
    fun nothingIsWaitedForBeforeItBeginsOrAfterItEnds() {
        val wait = StepWait()
        assertFalse(wait.waiting)
        assertEquals(0L, wait.ms(5_000))
        wait.begin(1_000)
        assertTrue(wait.waiting)
        wait.end()
        assertFalse(wait.waiting)
        assertEquals(0L, wait.ms(5_000))
    }

    @Test
    fun aSecondWaitStartsFromItsOwnBeginning() {
        val wait = StepWait()
        wait.begin(1_000)
        wait.end()
        wait.begin(9_000)
        assertEquals(9_000L, wait.since)
        assertEquals(500L, wait.ms(9_500))
    }

    @Test
    fun theLengthNeverRunsBackwards() {
        // A frame stamped before the wait began is not a negative wait.
        val wait = StepWait()
        wait.begin(5_000)
        assertEquals(0L, wait.ms(4_000))
    }
}
