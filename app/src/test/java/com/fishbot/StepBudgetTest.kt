package com.fishbot

import com.fishbot.record.FlowRunner
import com.fishbot.record.FlowStep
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

    private fun step(waitMs: Long, timeoutMs: Long) = FlowStep(
        id = "s",
        image = null,
        timeoutMs = timeoutMs,
        waitedMs = waitMs
    )

    @Test
    fun aLearnedWaitIsClampedIntoTheWindowTheWriterObeys() {
        assertEquals(
            "a learned 22s over a taught 8s waits the window's ceiling, not 22",
            12_000L,
            FlowRunner.budgetOf(step(waitMs = 22_000L, timeoutMs = 8_000L))
        )
        assertEquals(
            "with no learned wait, his own timeout is what the visit waits",
            8_000L,
            FlowRunner.budgetOf(step(waitMs = 0L, timeoutMs = 8_000L))
        )
    }
}
