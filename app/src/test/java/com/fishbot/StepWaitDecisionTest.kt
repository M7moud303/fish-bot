package com.fishbot

import com.fishbot.learn.WaitBudget
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The number a run waits, and the press that lowers it.
 *
 * A row carries three numbers: the taught timeout, a learned wait the app grew from what it measured, and
 * the timeout he set by hand. What the run waits is the learned one clamped into [timeout, 1.5 x timeout],
 * so a learned wait sits above the timeout by design and wins whenever it is larger. That is why a number
 * he sets can be lower than the one in force and change nothing at all - which is the case this arithmetic
 * has to name, because it is the whole reason the field exists.
 *
 * The write itself needs a row on disk and is covered by the store's own Robolectric test; what is checked
 * here is the decision, which is pure.
 */
class StepWaitDecisionTest {

    @Test
    fun aStepWithNoLearnedWaitWaitsWhatItWasTaught() {
        assertEquals(8_000L, WaitBudget.effectiveFor(taughtMs = 8_000L, learnedMs = 0L, overrideMs = 0L))
    }

    @Test
    fun aLearnedWaitAboveTheTimeoutIsTheOneInForce() {
        // Taught 8s, learned 11s: the run waits 11, not 8 - the clamp's floor is the timeout.
        assertEquals(11_000L, WaitBudget.effectiveFor(taughtMs = 8_000L, learnedMs = 11_000L, overrideMs = 0L))
    }

    @Test
    fun theWorkedCaseLowersToHisNumberAndWouldHaveStayedAtEleven() {
        // He sets 8s on a step whose learned wait is 11s. What the run waits today is 11s, so 8 is below it
        // and the learned wait has to go with the write - otherwise this is the press that does nothing.
        val waitedToday = WaitBudget.effectiveFor(taughtMs = 8_000L, learnedMs = 11_000L, overrideMs = 0L)
        assertEquals(11_000L, waitedToday)
        // After the write the override is the timeout and there is no learned wait left.
        assertEquals(8_000L, WaitBudget.effectiveFor(taughtMs = 8_000L, learnedMs = 0L, overrideMs = 8_000L))
    }

    @Test
    fun raisingHisNumberKeepsWhatTheAppLearned() {
        // 20s on the same step: 20 is above the 11s in force, so nothing learned is cleared, and the clamp's
        // floor is his number - which is why raising works today without this fix.
        assertEquals(20_000L, WaitBudget.effectiveFor(taughtMs = 8_000L, learnedMs = 11_000L, overrideMs = 20_000L))
    }

    @Test
    fun aLearnedWaitIsNeverMoreThanHalfAgainTheTaughtNumber() {
        assertEquals(12_000L, WaitBudget.effectiveFor(taughtMs = 8_000L, learnedMs = 40_000L, overrideMs = 0L))
        assertEquals(8_000L, WaitBudget.effectiveFor(taughtMs = 8_000L, learnedMs = 1_000L, overrideMs = 0L))
    }

    @Test
    fun hisNumberWinsOverALearnedWaitThatIsLarger() {
        // The one case the clamp got wrong: a learned wait above his own number used to win, so the page
        // and the stop line quoted a number he never typed.
        assertEquals(20_000L, WaitBudget.effectiveFor(taughtMs = 8_000L, learnedMs = 40_000L, overrideMs = 20_000L))
        assertEquals(20_000L, WaitBudget.effectiveFor(taughtMs = 8_000L, learnedMs = 11_000L, overrideMs = 20_000L))
    }

    @Test
    fun aRowWithNoTimeoutAtAllWaitsNothing() {
        assertEquals(0L, WaitBudget.effectiveFor(taughtMs = 0L, learnedMs = 11_000L, overrideMs = 0L))
    }
}
