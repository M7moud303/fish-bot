package com.fishbot

import com.fishbot.learn.AttemptHistory
import com.fishbot.learn.WaitBudget
import com.fishbot.record.FlowStep
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import org.junit.Assert.assertEquals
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
        assertEquals("a step slower than its ceiling settles at it", 22_500L, current.waitMs)
    }

    @Test
    fun aRowWithNoLearnedWaitSaysNothingAndALearnedOneSaysTheNumber() {
        assertNull(WaitBudget.note(step()))
        assertEquals("وقت الخطوة 16.0 ثانية (اتعلم)", WaitBudget.note(step(waitMs = 16_000L)))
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
