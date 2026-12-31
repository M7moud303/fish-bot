package com.fishbot

import com.fishbot.learn.AttemptHistory
import com.fishbot.record.FlowStep
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.record.StopWhy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A step's budget comes from what the step measured, not from a flat fifteen seconds.
 *
 * Every step was taught with one number and held to it for ever. A game update that adds a loading
 * animation, or a phone running hot, then turns every step into a timeout - and a timeout benches the
 * event, so a row whose picture is fine gets sent back to be taught again. What is pinned here is the
 * evidence side of the fix: the measured wait, the timeout that was late rather than absent, and the
 * fact that a late one is never counted against the step.
 */
class WaitBudgetTest {

    private fun attempt(waited: Long, outcome: String = "found", score: Double? = 0.9) =
        AttemptHistory.Attempt(
            stepId = "step-0",
            score = score,
            second = null,
            threshold = 0.8,
            outcome = outcome,
            waitedMs = waited
        )

    @Test
    fun aNumberOutsideTheStoresWindowIsNotTheWait() {
        // The deadline is built from this, so a row carrying 90000 - a hand edit, an older build, a restored backup -
        // was given a minute and a half to appear on every visit, out of the play cap, on a number the app's own
        // store refuses; and the step then stopped as STEP_OUTGREW_WAIT about a wait that was not stale.
        fun stepWith(overrideMs: Long) = FlowStep(
            id = "s1", image = "steps/s1.png", action = StepAction.TAP, timeoutMs = 15_000L,
            fallback = StepFallback.RETRY, timeoutOverrideMs = overrideMs
        )
        assertEquals(15_000L, com.fishbot.learn.WaitBudget.effective(stepWith(90_000L)))
        assertEquals(20_000L, com.fishbot.learn.WaitBudget.effective(stepWith(20_000L)))
        // And the same window on the three-number form the page and the store ask.
        assertEquals(15_000L, com.fishbot.learn.WaitBudget.effectiveFor(15_000L, 0L, 90_000L))
        assertEquals(20_000L, com.fishbot.learn.WaitBudget.effectiveFor(15_000L, 0L, 20_000L))
    }

    @Test
    fun theMeasuredWaitIsTheNinetiethPercentileOfTheHits() {
        // Ten hits, one to ten seconds: the step takes about ten seconds to appear, and a nine-second
        // budget would cut it off. The percentile is what the budget is argued from.
        val attempts = (1..10).map { attempt(it * 1_000L) }
        val health = AttemptHistory.health("step-0", attempts)!!
        assertEquals("the slow end of the hits", 9_000L, health.p90Wait)
        assertEquals("and ten of them were hits", 10, health.hits)
    }

    @Test
    fun aTimeoutThatRanOutNearTheMeasuredWaitIsLateNotAbsent() {
        // The step is known to take nine seconds. A timeout after six is the budget being short; one
        // after two is the picture not being there at all.
        val hits = (1..10).map { attempt(it * 1_000L) }
        val late = hits + attempt(6_000L, outcome = "timeout", score = null)
        val early = hits + attempt(2_000L, outcome = "timeout", score = null)

        assertEquals(
            "the one that waited most of the step's own time",
            1, AttemptHistory.health("step-0", late)!!.lateTimeouts
        )
        assertEquals(
            "and not the one that gave up early",
            0, AttemptHistory.health("step-0", early)!!.lateTimeouts
        )
    }

    @Test
    fun aLateTimeoutIsNeverAMiss() {
        // The word is outside MISSES, so it cannot raise a threshold or bench a row - the same reason
        // an unscored attempt cannot.
        val late = attempt(6_000L, outcome = "late", score = null)
        assertFalse("late is not a failure the history knows", late.missed)
        val health = AttemptHistory.health("step-0", listOf(attempt(9_000L), late))!!
        assertEquals("no miss was recorded", 0, health.misses)
        assertEquals("it is counted as looked at", 1, health.unscored)
    }

    @Test
    fun theBudgetIsZeroOnEveryStepThatHasNotEarnedOne() {
        // A step taught before this existed must run exactly as it did: no budget, its own timeout.
        val step = FlowStep(
            id = "s", image = null, action = StepAction.TAP,
            timeoutMs = 15_000L, fallback = StepFallback.STOP
        )
        assertEquals("no measured budget", 0L, step.waitMs)
        assertEquals(
            "and a step that has one carries it",
            20_000L,
            step.copy(waitMs = 20_000L).waitMs
        )
    }

    @Test
    fun theSlowStopDoesNotBlameTheEvent() {
        assertFalse("a slow step is not a broken event", StopWhy.STEP_SLOW.blamesTheEvent)
        assertTrue("a real timeout still is", StopWhy.STEP_TIMEOUT.blamesTheEvent)
        assertTrue(
            "and the two say different things",
            StopWhy.STEP_SLOW.line() != StopWhy.STEP_TIMEOUT.line()
        )
        assertTrue("the slow line tells him what to do", StopWhy.STEP_SLOW.next.contains("وقتها"))
    }

    @Test
    fun theCeilingShareIsTheSameArithmeticItReplaced() {
        // Both call sites wrote (taught * 3L) / 2L; they call ceilingOf now. If the two ever disagree the
        // learned wait changes for every step he has, so it is measured over a range, not asserted in a
        // comment.
        for (taught in listOf(1L, 2L, 3L, 7L, 100L, 101L, 999L, 1_000L, 2_500L, 7_777L, 60_000L, 600_001L)) {
            assertEquals(
                "taught=$taught",
                (taught * 3L) / 2L,
                com.fishbot.learn.WaitBudget.ceilingOf(taught)
            )
        }
    }
}
