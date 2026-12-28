package com.fishbot

import com.fishbot.record.AdaptiveThreshold
import com.fishbot.record.Fragility
import com.fishbot.store.StepRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fragile is judged at the bar the step plays at, not the one it was taught with.
 *
 * The runner judges a step at AdaptiveThreshold.effective(configured, record): a history of near misses
 * lowers the bar. Reading the configured number anywhere else calls a step fragile for scoring under a bar
 * it no longer runs at.
 */
class EffectiveBarTest {

    private val configured = 0.86

    /** A history of near misses, which is what makes the app lower the bar. */
    private val nearMisses = StepRecord(
        attempts = 6,
        hits = 0,
        scores = listOf(0.84, 0.83, 0.85, 0.84, 0.84, 0.85)
    )

    @Test
    fun theBarTheStepPlaysAtIsTheLoweredOne() {
        val bar = AdaptiveThreshold.effective(configured, nearMisses)
        assertTrue("the history has to move the bar for this test to mean anything", bar < configured)
        // 0.82 under the configured 0.86 would be fragile; at the bar it actually plays at, it is not.
        val atItsBar = Fragility.after(seen = 0.85, fragile = false, anchor = "", score = 0.82, threshold = bar)
        assertNull("nothing is marked at the bar the step plays at", atItsBar)
        val atTheTaughtBar = Fragility.after(
            seen = 0.85, fragile = false, anchor = "", score = 0.82, threshold = configured
        )
        assertTrue("the same score under the taught bar is fragile", atTheTaughtBar!!.fragile)
    }

    @Test
    fun aStepWithNoHistoryPlaysAtItsConfiguredBar() {
        assertEquals(configured, AdaptiveThreshold.effective(configured, null), 0.0)
        val after = Fragility.after(seen = 0.85, fragile = false, anchor = "", score = 0.82, threshold = configured)
        assertTrue(after!!.fragile)
    }

    @Test
    fun aScoreOverTheLoweredBarClearsNothingAndMarksNothing() {
        val bar = AdaptiveThreshold.effective(configured, nearMisses)
        // At the bar it plays at, the step is simply working: no flag, and nothing to write.
        val after = Fragility.after(
            seen = 0.85, fragile = false, anchor = "", score = 0.82, threshold = bar
        )
        assertEquals("the best score is kept and nothing is marked", null, after)
    }

    @Test
    fun theEntryStepKeepsItsTaughtBarAndNothingElseDoes() {
        // The one rule both the runner and the score notes read now: the path's first step is the
        // picture the row is recognised by, and is never lowered; the first step of a play sequence is
        // an ordinary step.
        assertEquals(configured, AdaptiveThreshold.barFor(configured, nearMisses, isEntryStep = true), 0.0)
        assertTrue(AdaptiveThreshold.barFor(configured, nearMisses, isEntryStep = false) < configured)
    }
}
