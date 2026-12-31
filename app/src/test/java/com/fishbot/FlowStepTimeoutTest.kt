package com.fishbot

import com.fishbot.record.FlowLoader
import com.fishbot.record.budgetOf
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A flow step's timeout is the number the run uses, resolved by the store's own rule.
 *
 * The flow parser read the taught number and kept his override beside it raw, so a step's `timeoutMs` and the
 * deadline the runner builds from WaitBudget were two different numbers: an in-bounds override made the runner's
 * late-timeout test true by construction and stopped a healthy step as STEP_OUTGREW_WAIT, and an out-of-bounds one
 * reached the step page as if it were in force.
 */
class FlowStepTimeoutTest {

    private fun step(json: String) = FlowLoader.stepOf(JSONObject(json), 0, "", null)

    @Test
    fun aFlowStepUsesHisTimeoutWhenItIsInsideTheWindow() {
        val inside = step("""{"id":"s1","timeoutMs":15000,"timeoutOverrideMs":20000}""")
        assertEquals("his number is what the run waits", 20_000L, inside.timeoutMs)
        assertEquals(20_000L, inside.timeoutOverrideMs)
        // The deadline the runner builds is the same number, so a late timeout can only mean a learned wait.
        assertEquals(inside.timeoutMs, budgetOf(inside))
    }

    @Test
    fun aNumberOutsideTheWindowIsNotInForceOnAFlowStep() {
        val outside = step("""{"id":"s1","timeoutMs":15000,"timeoutOverrideMs":90000}""")
        assertEquals("the taught number is what the run waits", 15_000L, outside.timeoutMs)
        assertEquals("a number the store refuses is not kept as his", 0L, outside.timeoutOverrideMs)
        assertEquals(15_000L, budgetOf(outside))
    }
}
