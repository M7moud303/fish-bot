package com.fishbot

import com.fishbot.record.FlowStep
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.record.budgetOf
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The wait a step earned never outranks the timeout he set by hand.
 *
 * WaitBudget learns inside [taught, 1.5 x taught] and hands the step back unchanged when there is
 * nothing to propose, so a wait stored while the taught timeout was 15s survives a later 8s override -
 * and budgetOf read the learned number first and never clamped it. He changed a number, the app
 * ignored it, and the row showed him the learned number as if it were his.
 */
class StepBudgetTest {

    /**
     * A step whose LEARNED wait is [waitMs].
     *
     * It was written into `waitedMs`, which is the pause he left before the press at teach time - a
     * different number in a different field - so the step had no learned wait at all, `effective` answered
     * the taught timeout, and the test asserted a clamp it never exercised. Its own first case expected
     * 12_000 and got 8_000: the code was right, the fixture was asking about another step.
     */
    private fun step(waitMs: Int, timeoutMs: Long) = FlowStep(
        id = "s",
        image = null,
        action = StepAction.TAP,
        timeoutMs = timeoutMs,
        fallback = StepFallback.RETRY,
        waitMs = waitMs.toLong()
    )

    @Test
    fun aLearnedWaitIsClampedIntoTheWindowTheWriterObeys() {
        assertEquals(
            "a learned 22s over a taught 8s waits the window's ceiling, not 22",
            12_000L,
            budgetOf(step(waitMs = 22_000, timeoutMs = 8_000L))
        )
        assertEquals(
            "with no learned wait, his own timeout is what the visit waits",
            8_000L,
            budgetOf(step(waitMs = 0, timeoutMs = 8_000L))
        )
    }
}
