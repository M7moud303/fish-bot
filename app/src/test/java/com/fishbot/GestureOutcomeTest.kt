package com.fishbot

import com.fishbot.record.GestureOutcome
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The gesture answer is assigned, not latched.
 *
 * The latch is the defect this holder exists to prevent: a completed gesture that wrote nothing would leave the first
 * cancellation standing for the rest of the run, and every press after it would be settled as cancelled.
 */
class GestureOutcomeTest {

    @Test
    fun `a cancellation is remembered`() {
        val outcome = GestureOutcome()
        outcome.onOutcome(false)
        assertTrue(outcome.cancelled)
    }

    @Test
    fun `a completed gesture clears an earlier cancellation`() {
        val outcome = GestureOutcome()
        outcome.onOutcome(false)
        outcome.onOutcome(true)
        assertFalse("a completion after a cancellation is not still a cancellation", outcome.cancelled)
    }

    @Test
    fun `a settled press does not leave the answer standing`() {
        val outcome = GestureOutcome()
        outcome.onOutcome(false)
        outcome.clear()
        assertFalse(outcome.cancelled)
    }
}
