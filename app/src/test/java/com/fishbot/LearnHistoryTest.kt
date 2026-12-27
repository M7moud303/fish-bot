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
 * The ledger read back: what one line says, and what a step's lines say together.
 *
 * The lines here are written by RunLedger.line itself rather than typed by hand, so a change to the
 * format on either side breaks these tests instead of quietly producing attempts nobody can read.
 */
class LearnHistoryTest {

    private fun found(step: String = "s1", score: Double = 0.91, second: Double = 0.42) = RunLedger.line(
        at = 1L,
        event = "rowpath:event-1",
        step = step,
        attempt = 1,
        match = Match(x = 10, y = 20, width = 30, height = 40, score = score, runnerUp = second, templateScale = 1f),
        threshold = 0.86,
        waitedMs = 900,
        outcome = "found"
    )

    private fun timedOut(step: String = "s1") = RunLedger.line(
        at = 2L,
        event = "rowpath:event-1",
        step = step,
        attempt = 2,
        match = null,
        threshold = 0.86,
        waitedMs = 12000,
        outcome = "timeout"
    )

    @Test
    fun aFoundLineCarriesItsScoreAndItsRunnerUp() {
        val attempt = AttemptHistory.parse(found())!!
        assertEquals("s1", attempt.stepId)
        assertEquals(0.91, attempt.score!!, 1e-9)
        assertEquals(0.42, attempt.second!!, 1e-9)
        assertEquals(0.86, attempt.threshold, 1e-9)
        assertTrue(attempt.found)
    }

    @Test
    fun aTimeoutLineHasNoScoreAndSaysSoRatherThanZero() {
        // The runner gives up at the threshold, so the best score under it was never written. Zero
        // would read as "the step was nowhere on the screen", which is a different fact.
        val attempt = AttemptHistory.parse(timedOut())!!
        assertNull(attempt.score)
        assertFalse(attempt.found)
    }

    @Test
    fun aLineWithNoStepOrNoOutcomeIsNotAnAttempt() {
        assertNull(AttemptHistory.parse(""))
        assertNull(AttemptHistory.parse("t=1 step=s1 score=0.9"))
        assertNull(AttemptHistory.parse("t=1 outcome=found"))
    }

    @Test
    fun aRunBoundaryIsNotAnAttempt() {
        // The ledger now opens and closes a run with its own lines. A run that was cut off - killed,
        // force-stopped, the phone rebooted - has a begin and no end, and its attempts are still
        // attempts: begin, two tries, nothing else, is two attempts and not three.
        val text = listOf(
            "run=begin t=1",
            found(),
            timedOut(),
            "run=end t=9"
        ).joinToString("\n")
        val attempts = AttemptHistory.parseAll(text)
        assertEquals("two attempts, not four lines and not three", 2, attempts.size)
        assertEquals(1, attempts.count { it.found })

        val cutOff = listOf("run=begin t=1", found(), timedOut()).joinToString("\n")
        assertEquals("a run with no end still counts its own attempts", 2, AttemptHistory.parseAll(cutOff).size)
    }

    @Test
    fun aStepsLinesFoldIntoTheTwoNumbersAThresholdNeeds() {
        val text = listOf(
            found(score = 0.95),
            found(score = 0.88),
            found(score = 0.91),
            RunLedger.line(1L, "rowpath:event-1", "s1", 3, Match(x = 1, y = 2, width = 3, height = 4, score = 0.79, runnerUp = 0.2, templateScale = 1f), 0.86, 800, "timeout"),
            RunLedger.line(1L, "rowpath:event-1", "s1", 4, Match(x = 1, y = 2, width = 3, height = 4, score = 0.71, runnerUp = 0.2, templateScale = 1f), 0.86, 800, "timeout")
        ).joinToString("\n")
        val health = AttemptHistory.healthOf(AttemptHistory.parseAll(text))["s1"]!!
        assertEquals(3, health.hits)
        assertEquals(2, health.misses)
        assertEquals(0.88, health.worstHit, 1e-9)
        assertEquals(0.79, health.bestMiss, 1e-9)
        assertEquals(0.09, health.gap, 1e-9)
    }

    @Test
    fun anUnscoredTimeoutIsCountedAndNotGuessedAt() {
        val text = listOf(found(), timedOut(), timedOut()).joinToString("\n")
        val health = AttemptHistory.healthOf(AttemptHistory.parseAll(text))["s1"]!!
        assertEquals(1, health.hits)
        assertEquals(0, health.misses)
        assertEquals(2, health.unscored)
        assertEquals(0.0, health.bestMiss, 1e-9)
    }

    @Test
    fun aHitFoundByARouteIsStillAHit() {
        // The outcome word has carried the route since the search learned to say which one found it,
        // and a reader that compared whole words counted every routed hit as a word it had not been
        // taught - so a step that only ever matched through a route looked like one that had never
        // matched at all, and its hits were never counted as evidence.
        val routed = AttemptHistory.parse(found().replace("outcome=found", "outcome=found:exact"))!!
        assertTrue("found:exact is a hit", routed.found)
        assertFalse("and it is not a miss", routed.missed)
        val colour = AttemptHistory.parse(found().replace("outcome=found", "outcome=found:colour62"))!!
        assertTrue("found:colour62 is a hit too", colour.found)
    }

    @Test
    fun theColourSeparationIsItsOwnField() {
        // The number the ambiguity gate accepted a hit on is read from its own field, not from the
        // outcome word: a suffix does not survive a change of wording, a field does.
        val line = found().replace("outcome=found", "outcome=found:colour62") + " colour=62"
        val attempt = AttemptHistory.parse(line)!!
        assertTrue(attempt.found)
        assertEquals(62.0, attempt.colour, 1e-9)
        assertEquals(
            "a line with no colour field says so rather than guessing",
            -1.0, AttemptHistory.parse(found())!!.colour, 1e-9
        )
    }
}
