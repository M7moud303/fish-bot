package com.fishbot

import com.fishbot.record.FlowStep
import com.fishbot.record.StepAction
import com.fishbot.record.StepClock
import com.fishbot.record.StepFallback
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
        // The clock starts after the pause, so the miss it saw during the pause is not against the step.
        assertFalse(StepClock.expired(5_000L, started, 12_000L))
        // The budget runs out twelve seconds after the tap that started the pause, not twelve after the clock did:
        // the pause is already inside the timeout the teach stored (waited + 8s), and granting it again held the
        // run for sixteen seconds from the previous tap while every line said twelve.
        val deadline = StepClock.deadlineOf(started, lastTap, 4_000, 12_000L, pauseInside = true)
        assertEquals(13_000L, deadline)
        assertFalse(StepClock.expiredAt(12_999L, deadline))
        assertTrue(StepClock.expiredAt(13_000L, deadline))
    }

    @Test
    fun thePauseIsInsideTheBudgetAndNotAddedToIt() {
        // The case that showed the double count: taught with a 6s pause, so timeoutFor stores 14000. The step must be
        // out at 15000 from the previous tap - 1000 + 14000 - and not at 21000, which is what waiting the pause and
        // then granting the whole budget gave.
        val lastTap = 1_000L
        val started = StepClock.startsAt(2_000L, lastTap, 6_000)
        assertEquals(7_000L, started)
        val budget = 14_000L
        val deadline = StepClock.deadlineOf(started, lastTap, 6_000, budget, pauseInside = true)
        assertTrue(StepClock.expiredAt(15_000L, deadline))
        assertFalse(StepClock.expiredAt(14_999L, deadline))
        // And a step reached long after the last tap has already waited its pause: its budget starts now.
        val late = StepClock.startsAt(61_000L, lastTap, 6_000)
        assertEquals(61_000L, late)
        assertEquals(75_000L, StepClock.deadlineOf(late, lastTap, 6_000, budget, pauseInside = true))
        // A step with no pause, and a clock that never started, are unchanged.
        assertEquals(2_000L + 14_000L, StepClock.deadlineOf(2_000L, 1_000L, 0, budget, pauseInside = true))
        assertEquals(0L, StepClock.deadlineOf(0L, 1_000L, 6_000, budget, pauseInside = true))
        assertFalse(StepClock.expiredAt(1_000_000L, 0L))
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
    fun theBudgetStartsWhereTheDeadlineIsMeasuredFrom() {
        // The deadline and the half-time that opens the full size search are two halves of one budget, so both read
        // the same moment. The elapsed from the clock's start is short by the pause, and the two halves disagreed by
        // exactly that much: a 6s pause with a 14s budget opened the search one second before the step died, and an
        // 8s pause never opened it at all.
        val lastTap = 1_000L
        val started = StepClock.startsAt(2_000L, lastTap, 8_000)
        assertEquals(9_000L, started)
        val from = StepClock.budgetStart(started, lastTap, 8_000, pauseInside = true)
        assertEquals(lastTap, from)
        val budget = 14_000L
        // Seven seconds after the previous tap is half the budget: the search opens there.
        assertEquals(7_000L, StepClock.elapsed(8_000L, from))
        assertEquals(7_000L, StepClock.elapsed(8_000L, from))
        assertTrue(
            "the step is still alive at the half-time",
            !StepClock.expiredAt(8_000L, StepClock.deadlineOf(started, lastTap, 8_000, budget, pauseInside = true))
        )
        // A step reached long after the last tap has already waited its pause: the budget starts at the clock.
        val late = StepClock.startsAt(61_000L, lastTap, 8_000)
        assertEquals(late, StepClock.budgetStart(late, lastTap, 8_000, pauseInside = true))
        // A step with no pause, and a clock that never started.
        assertEquals(2_000L, StepClock.budgetStart(2_000L, lastTap, 0, pauseInside = true))
        assertEquals(0L, StepClock.budgetStart(0L, lastTap, 8_000, pauseInside = true))
    }

    @Test
    fun theTaughtAndTheLearnedNumberBothHaveThePauseInsideThem() {
        // The teach stores waited + 8s, so the taught number contains the pause - and so does a learned one: the
        // learner takes its target from the ledger's waited=, which is written on this same budget clock, and
        // WaitBudget.pauseInsideBudget answers true for a row with no override. His own number is the one that does
        // not, because the dialog asks for the time the step is given to appear, which is search time. Measured on the
        // wrong base the pause came out twice, and at the floor it gave a guaranteed timeout on a row that was fine.
        val lastTap = 10_000L
        val pause = 6_000
        val started = StepClock.startsAt(11_000L, lastTap, pause)
        assertEquals(16_000L, started)
        // Taught: the pause is inside the 14000, so the step dies 14000 after the tap.
        assertEquals(24_000L, StepClock.deadlineOf(started, lastTap, pause, 14_000L, pauseInside = true))
        // His own 10 seconds: the pause is not inside it, so it gets its full ten after the pause.
        assertEquals(26_000L, StepClock.deadlineOf(started, lastTap, pause, 10_000L, pauseInside = false))
        // A learned 21 seconds: inside it too, so it dies 21000 after the tap - which is the same answer
        // aLearnedWaitIsMeasuredFromTheTapLikeTheTaughtOne gets through the flag itself.
        assertEquals(31_000L, StepClock.deadlineOf(started, lastTap, pause, 21_000L, pauseInside = true))
        // And the full-search base follows the same flag.
        assertEquals(lastTap, StepClock.budgetStart(started, lastTap, pause, pauseInside = true))
        assertEquals(started, StepClock.budgetStart(started, lastTap, pause, pauseInside = false))
    }

    @Test
    fun anOverrideTheStoreRefusesLeavesThePauseInsideTheBudget() {
        // A row carrying 90000 - a hand edit, an older build, a restored backup - is refused by WaitBudget.effective,
        // so the taught number is what the run waits by and the pause is inside it. Read as "nothing stored", the
        // pause was waited before the clock started and then added again: the page said 15 and the run waited 21.
        val lastTap = 10_000L
        val started = StepClock.startsAt(11_000L, lastTap, 6_000)
        assertEquals(16_000L, started)
        val budget = 15_000L
        // The pause is inside: out 15000 after the tap.
        assertEquals(25_000L, StepClock.deadlineOf(started, lastTap, 6_000, budget, pauseInside = true))
        // And the answer the flag has to give, which is the store's rule, not "nothing stored".
        val refused = FlowStep(
            id = "s1", image = "steps/s1.png", action = StepAction.TAP, timeoutMs = budget,
            fallback = StepFallback.RETRY, waitedMs = 6_000, timeoutOverrideMs = 90_000L
        )
        assertTrue(
            "an override the store refuses leaves the pause inside the taught budget",
            com.fishbot.learn.WaitBudget.pauseInsideBudget(refused)
        )
        assertEquals(budget, com.fishbot.learn.WaitBudget.effective(refused))
        // Nothing stored, an in-window override and a learned wait are the other three answers.
        assertTrue(com.fishbot.learn.WaitBudget.pauseInsideBudget(refused.copy(timeoutOverrideMs = 0L)))
        assertFalse(com.fishbot.learn.WaitBudget.pauseInsideBudget(refused.copy(timeoutOverrideMs = 20_000L)))
        // A learned wait is learned from the ledger's waited=, which is written on the budget's own clock and so
        // already contains the pause: it is not a search time, and taking the pause out of it gave the step less than
        // its own hits needed.
        assertTrue(
            com.fishbot.learn.WaitBudget.pauseInsideBudget(refused.copy(timeoutOverrideMs = 0L, waitMs = 21_000L))
        )
    }

    @Test
    fun aLearnedWaitIsMeasuredFromTheTapLikeTheTaughtOne() {
        // The learner's number comes from the ledger's waited=, which is written on the budget clock - the tap - so it
        // already contains the pause. Measured instead from the clock's start, a step whose hits needed 21 seconds got
        // 27: every visit over its own budget by exactly the recorded pause, and the row's caption printing 21.
        val lastTap = 10_000L
        val pause = 6_000
        val started = StepClock.startsAt(11_000L, lastTap, pause)
        val learned = FlowStep(
            id = "s1", image = "steps/s1.png", action = StepAction.TAP, timeoutMs = 14_000L,
            fallback = StepFallback.RETRY, waitedMs = pause, waitMs = 21_000L
        )
        assertTrue(com.fishbot.learn.WaitBudget.pauseInsideBudget(learned))
        val from = StepClock.budgetStart(started, lastTap, pause, com.fishbot.learn.WaitBudget.pauseInsideBudget(learned))
        assertEquals(lastTap, from)
        assertEquals(31_000L, StepClock.deadlineOf(
            started, lastTap, pause, com.fishbot.learn.WaitBudget.effective(learned),
            com.fishbot.learn.WaitBudget.pauseInsideBudget(learned)
        ))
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
