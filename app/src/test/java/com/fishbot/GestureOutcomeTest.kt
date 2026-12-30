package com.fishbot

import com.fishbot.record.GestureOutcome
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The gesture answer is assigned, not latched - and it is the answer to one press, not to the next.
 *
 * The latch is the defect this holder exists to prevent: a completed gesture that wrote nothing would leave the first
 * cancellation standing for the rest of the run, and every press after it would be settled as cancelled.
 *
 * The second defect is the one a latch-free holder still had: the answer arrives after the gesture, so it can land
 * after the next press has already gone out. Read without the time it arrived, one press's cancellation was charged
 * to the press after it - a press off the run's count, and a dead-tap count that never rose for a press that did
 * nothing. Every call here passes the arrival time, which is why this test needs no Android clock.
 */
class GestureOutcomeTest {

    @Test
    fun `a cancellation is remembered`() {
        val outcome = GestureOutcome()
        outcome.onOutcome(false, at = 1_000L)
        assertTrue(outcome.cancelled)
        assertTrue("and it belongs to the press that was out at the time", outcome.cancelledSince(900L))
    }

    @Test
    fun `a completed gesture clears an earlier cancellation`() {
        val outcome = GestureOutcome()
        outcome.onOutcome(false, at = 1_000L)
        outcome.onOutcome(true, at = 1_100L)
        assertFalse("a completion after a cancellation is not still a cancellation", outcome.cancelled)
        assertFalse(outcome.cancelledSince(1_050L))
    }

    @Test
    fun `a settled press does not leave the answer standing`() {
        val outcome = GestureOutcome()
        outcome.onOutcome(false, at = 1_000L)
        outcome.clear()
        assertFalse(outcome.cancelled)
        assertFalse("and its time went with it", outcome.cancelledSince(0L))
    }

    @Test
    fun `an answer that arrived before this press left is not this press's`() {
        val outcome = GestureOutcome()
        // The previous press was cancelled, and its answer came in at 1000.
        outcome.onOutcome(false, at = 1_000L)
        // This press left at 1250 - a repeat step presses again 250ms later, inside the answer's own window.
        assertFalse(
            "the press after a cancelled one is not cancelled by it",
            outcome.cancelledSince(1_250L)
        )
        assertTrue("while the press it does belong to still reads as cancelled", outcome.cancelled)
    }

    @Test
    fun `a completion that arrives late does not clear a cancellation it predates`() {
        val outcome = GestureOutcome()
        // Press A's cancellation, and then press B's, which is the newer fact.
        outcome.onOutcome(false, at = 1_300L)
        // A's completion lands afterwards, carrying its own - older - arrival time.
        outcome.onOutcome(true, at = 1_300L)
        assertTrue(
            "a stale completion cleared a cancellation that arrived with it or later",
            outcome.cancelledSince(1_250L)
        )
        // And a completion that is genuinely newer still clears, which is the behaviour that worked.
        outcome.onOutcome(true, at = 1_400L)
        assertFalse(outcome.cancelledSince(1_250L))
    }
}
