package com.fishbot

import com.fishbot.learn.AttemptHistory
import com.fishbot.learn.WaitBudget
import com.fishbot.record.FlowStep
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The writing half: a step's wait is learned from its own hits, slowly, inside what he taught.
 *
 * WaitBudgetTest pins the evidence (the p90 and the late timeout). This pins what may be done with it:
 * five hits before it moves at all, never shorter than his own timeout, never more than half again, and one
 * fifth of the way per proposal so a single slow evening cannot set a budget.
 */
class WaitLearnTest {

    private fun step(waitMs: Long = 0L, timeoutMs: Long = 15_000L) = FlowStep(
        id = "s1",
        image = "steps/s1.png",
        action = StepAction.TAP,
        timeoutMs = timeoutMs,
        fallback = StepFallback.RETRY,
        waitMs = waitMs
    )

    private fun health(hits: Int = 5, p90: Long = 20_000L) = AttemptHistory.Health(
        stepId = "s1",
        hits = hits,
        misses = 0,
        unscored = 0,
        worstHit = 0.9,
        bestMiss = 0.0,
        medianHit = 0.9,
        lastThreshold = 0.86,
        p90Wait = p90
    )

    @Test
    fun fourHitsAreNotAMeasurement() {
        assertNull(WaitBudget.learn(step(), health(hits = 4)))
        assertNull(WaitBudget.learn(step(), null))
    }

    @Test
    fun theWaitNeverShrinksBelowWhatHeTaught() {
        // The hits came in at eight seconds against a fifteen-second timeout: a fast step, and the budget he
        // taught it stays exactly as it is.
        assertNull(WaitBudget.learn(step(), health(p90 = 8_000L)))
    }

    @Test
    fun oneProposalMovesAFifthOfTheWay() {
        // Taught 15s, p90 20s: the target is 20s, and one proposal may take a fifth of the 5s gap.
        assertEquals(16_000L, WaitBudget.learn(step(), health(p90 = 20_000L)))
    }

    @Test
    fun itSettlesAtTheCeilingAndNeverPassesIt() {
        var current = step()
        var rounds = 0
        while (rounds++ < 40) {
            val next = WaitBudget.learn(current, health(p90 = 60_000L)) ?: break
            assertTrue("never more than half again", next <= 22_500L)
            current = current.copy(waitMs = next)
        }
        // Within one write of the ceiling, not on it: learn() refuses a change smaller than
        // MIN_CHANGE_MS (250ms) because it is not worth writing to a taught file, so the approach stops
        // a fraction short by design. Asserting exactly 22,500 asked for a number the rule forbids.
        assertTrue(
            "a step slower than its ceiling settles within one write of it, never above",
            current.waitMs in (22_500L - WaitBudget.MIN_CHANGE_MS) until 22_501L
        )
    }

    @Test
    fun aRowWithNoLearnedWaitSaysNothingAndALearnedOneSaysTheNumber() {
        assertNull(WaitBudget.note(step()))
        assertEquals("وقت الخطوة 16.0 ثانية (اتعلم)", WaitBudget.note(step(waitMs = 16_000L)))
    }

    /**
     * The number the row is captioned with is the number the run waits on.
     *
     * timeoutMs 8000 with a stored wait of 22000: the clamp pulls it down to 12000, so the caption says
     * 12.0 and not 22.0, and the stop is classified STEP_TIMEOUT rather than STEP_OUTGREW_WAIT - the
     * learned wait is not above his own number once it has been clamped, so nothing "outgrew" it. Before
     * this, the caption printed the stored number and the classification blamed a stale learned wait for
     * a timeout that was his own.
     */
    @Test
    fun theEffectiveWaitIsTheOneTheRunUsesAndTheOneTheRowShows() {
        val stored = step(waitMs = 22_000L, timeoutMs = 8_000L)
        assertEquals(12_000L, WaitBudget.effective(stored))
        assertEquals("وقت الخطوة 12.0 ثانية (اتعلم)", WaitBudget.note(stored))
        // The ceiling is half again as much as he taught, so a clamped wait IS above his number - by
        // design, and this line used to assert the opposite of the number two lines above it.
        assertEquals(stored.timeoutMs * 3 / 2, WaitBudget.effective(stored))
        // And a wait that really is above his number still reads as learned.
        val learned = step(waitMs = 12_000L, timeoutMs = 8_000L)
        assertEquals(12_000L, WaitBudget.effective(learned))
        assertTrue(WaitBudget.effective(learned) > learned.timeoutMs)
        // A wait equal to his timeout is his timeout: the row does not caption it.
        assertNull(WaitBudget.note(step(waitMs = 8_000L, timeoutMs = 8_000L)))
    }

    @Test
    fun theListComesBackWithOnlyTheStepsThatLearnedSomething() {
        val known = step()
        val unknown = FlowStep("s2", "steps/s2.png", StepAction.TAP, 15_000L, StepFallback.STOP)
        val out = WaitBudget.apply(listOf(known, unknown), mapOf("s1" to health(p90 = 20_000L)))
        assertEquals(16_000L, out[0].waitMs)
        assertEquals(0L, out[1].waitMs)
    }
}
