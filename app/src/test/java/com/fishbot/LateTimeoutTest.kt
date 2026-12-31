package com.fishbot

import com.fishbot.learn.AttemptHistory
import com.fishbot.learn.ThresholdPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A timeout that waited out the step's own budget is evidence about the wait, not about the picture.
 *
 * The count that says so could not fire: waits came from hits only, so a step with no hits had a p90 of 0, the
 * budget was never supplied, both floor terms were 0, the floor became Long.MAX_VALUE and the count was 0 on every
 * step however late the timeouts were. What he read instead was «المشكلة في الصورة مش في الرقم» and he re-taught a
 * picture that was fine while the step kept timing out.
 */
class LateTimeoutTest {

    private fun timeout(waited: Long, step: String = "s1") = AttemptHistory.Attempt(
        stepId = step,
        score = null,
        second = null,
        threshold = 0.86,
        outcome = "timeout",
        waitedMs = waited
    )

    private fun health(waited: Long, budget: Long) =
        AttemptHistory.healthOf(listOf(timeout(waited), timeout(waited)), budgetOf = { budget })["s1"]!!

    @Test
    fun aTimeoutThatWaitedOutTheBudgetIsCountedAndTheVerdictNamesTheWait() {
        val h = health(waited = 2900, budget = 3000)
        assertEquals(2, h.lateTimeouts)
        val verdict = ThresholdPolicy.judge(h, 0.86)
        assertFalse(verdict.needsRecut)
        assertEquals(ThresholdPolicy.Reason.LATE_TIMEOUT, verdict.reason)
        // The sentence he acts on: it says the wait ran out, and it says what to do about it.
        assertTrue(verdict.because, verdict.because.contains("زوّد وقت الخطوة"))
    }

    @Test
    fun anEarlyTimeoutIsStillAPictureThatIsNotThere() {
        val h = health(waited = 200, budget = 3000)
        assertEquals(0, h.lateTimeouts)
        val verdict = ThresholdPolicy.judge(h, 0.86)
        assertTrue(verdict.needsRecut)
        assertEquals(ThresholdPolicy.Reason.NEVER_FOUND, verdict.reason)
    }

    @Test
    fun theBudgetIsHalfTheFloorAndWithoutItNothingIsLate() {
        // No budget, no p90, no floor: the state every step was in before the budget was passed in.
        assertEquals(0, health(waited = 2900, budget = 0).lateTimeouts)
    }
}
