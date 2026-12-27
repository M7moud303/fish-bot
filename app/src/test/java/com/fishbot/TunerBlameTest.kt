package com.fishbot

import com.fishbot.learn.AttemptHistory
import com.fishbot.record.Match
import com.fishbot.record.RunLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tuner may only argue from attempts that were the step's to fail.
 *
 * A step that timed out while the phone had no network, or another app was in front, or the capture was not running
 * says nothing about its picture. Read as a miss it becomes evidence that the step needs more confidence, and the loop
 * tightens the matcher until everything times out - the failure mode that makes the tuner worse than no tuner at all.
 * The tuner is not wired yet, which is why this is fixed while it costs nothing.
 */
class TunerBlameTest {

    private fun line(outcome: String, blame: Boolean?, score: Double? = 0.62) = RunLedger.line(
        at = 1L,
        event = "rowpath:event-1",
        step = "s1",
        attempt = 1,
        match = score?.let { Match(10, 20, 30, 40, it, -1.0, templateScale = 1f) },
        threshold = 0.86,
        waitedMs = 12_000,
        outcome = outcome,
        blame = blame
    )

    @Test
    fun anAttemptThePhoneCausedIsNotAMiss() {
        val attempt = AttemptHistory.parse(line("timeout", blame = false))!!
        assertFalse(attempt.missed)
        val health = AttemptHistory.health("s1", listOf(attempt))
        // Not a hit, not a miss, and not even counted as something looked at: it is not evidence.
        assertNull("nothing about this step was learned from it", health)
    }

    @Test
    fun anAttemptTheStepCausedIsStillAMiss() {
        val attempt = AttemptHistory.parse(line("timeout", blame = true))!!
        assertTrue(attempt.missed)
        val health = AttemptHistory.health("s1", listOf(attempt))!!
        assertEquals(1, health.misses)
        assertEquals(0.62, health.bestMiss, 1e-9)
    }

    @Test
    fun aLineThatSaysNothingIsReadAsItAlwaysWas() {
        // Every line written before this field existed has no blame=, and silence is not a verdict: those attempts
        // keep counting exactly as they did.
        val attempt = AttemptHistory.parse(line("timeout", blame = null))!!
        assertNull(attempt.blame)
        assertTrue(attempt.missed)
        assertEquals(1, AttemptHistory.health("s1", listOf(attempt))!!.misses)
    }

    @Test
    fun onePhoneCausedAttemptDoesNotHideTheRealOnes() {
        // The negative control: a run of genuine misses still reaches the health, so the attribution cannot swallow
        // the failures it is meant to leave alone.
        val attempts = listOf(
            AttemptHistory.parse(line("timeout", blame = false))!!,
            AttemptHistory.parse(line("timeout", blame = true))!!,
            AttemptHistory.parse(line("timeout", blame = true))!!
        )
        assertEquals(2, AttemptHistory.health("s1", attempts)!!.misses)
    }
}
