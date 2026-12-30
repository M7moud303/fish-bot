package com.fishbot

import com.fishbot.learn.AttemptHistory
import com.fishbot.learn.ThresholdPolicy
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

    /** Two placements that both passed the line, and the runner would not choose between them. */
    private fun ambiguous(step: String = "s1", score: Double = 0.88, second: Double = 0.87) = RunLedger.line(
        at = 3L,
        event = "rowpath:event-1",
        step = step,
        attempt = 1,
        match = Match(10, 20, 30, 40, score, second, templateScale = 1f),
        threshold = 0.86,
        waitedMs = 900,
        outcome = RunLedger.AMBIGUOUS
    )

    @Test
    fun aRefusalToGuessIsNeitherAHitNorAMiss() {
        val attempt = AttemptHistory.parse(ambiguous())!!
        assertEquals("s1", attempt.stepId)
        assertEquals(0.88, attempt.score!!, 1e-9)
        assertFalse(attempt.found)
        assertFalse(attempt.missed)
        assertTrue(attempt.refused)
    }

    @Test
    fun aRefusalNeverCountsAsAMissOrAsEvidenceTheStepIsGone() {
        // Two refusals is what it takes for a miss count to reach MIN_MISSES, and it must not: a step
        // whose control is on the screen twice has been found, not lost, and the verdict it would earn
        // is a new picture - the one fix that cannot help a screen with two of the same button.
        val text = listOf(ambiguous(), ambiguous(), ambiguous()).joinToString("\n")
        val health = AttemptHistory.healthOf(AttemptHistory.parseAll(text))["s1"]!!
        assertEquals(3, health.refusals)
        assertEquals(0, health.misses)
        assertEquals(0, health.unscored)
        assertEquals(3, health.total)
        assertEquals(0.0, health.bestMiss, 1e-9)
        assertFalse(ThresholdPolicy.judge(health, 0.86).needsRecut)
    }

    @Test
    fun theWordTheRunnerActuallyWritesIsARefusalToo() {
        // The helper above writes the bare word, and no writer produces it: the runner passes
        // "rejected:ambiguous", which the line carries as outcome=rejected route=ambiguous and the
        // reader rebuilds. The reader knew only the bare word, so every refusal on his phone counted as
        // an unscored look - and two of those earn a re-teach of a picture that is fine, on a screen
        // where the control appears twice.
        val line = RunLedger.line(
            at = 3L,
            event = "rowpath:event-1",
            step = "s1",
            attempt = 1,
            match = Match(10, 20, 30, 40, 0.88, 0.87, templateScale = 1f),
            threshold = 0.86,
            waitedMs = 900,
            outcome = "rejected:ambiguous"
        )
        assertTrue(AttemptHistory.parse(line)!!.refused)
        val health = AttemptHistory.healthOf(
            AttemptHistory.parseAll(listOf(line, line).joinToString("\n"))
        )["s1"]!!
        assertEquals(2, health.refusals)
        assertEquals(0, health.unscored)
        assertFalse(ThresholdPolicy.judge(health, 0.86).needsRecut)
    }

    @Test
    fun twoMissesBesideARefusalStillEarnTheRetEach() {
        // The refusal is a look the reader counts on its own, and subtracting it from the misses took
        // away looks that were never added: two scored timeouts beside one ambiguous line counted as
        // one, so a step looked for twice on the row he was on was told «لسه ما اتنفذتش على شاشة فيها
        // الخطوة» and the review proposed nothing. A control that appears twice on one screen is
        // exactly what this game produces, so the refusal is not rare.
        val scoredTimeout = RunLedger.line(
            5L, "rowpath:event-1", "s1", 2,
            Match(1, 2, 3, 4, 0.71, 0.2, templateScale = 1f), 0.86, 12000, "timeout"
        )
        val health = AttemptHistory.healthOf(
            AttemptHistory.parseAll(listOf(scoredTimeout, scoredTimeout, ambiguous()).joinToString("\n"))
        )["s1"]!!
        assertEquals(2, health.misses)
        assertEquals(1, health.refusals)
        val verdict = ThresholdPolicy.judge(health, 0.86)
        assertTrue(verdict.needsRecut)
        assertEquals(ThresholdPolicy.Reason.NEVER_FOUND, verdict.reason)
        // The count is said in Arabic words now (053b3ffe, Counts.attempts): two attempts read
        // «محاولتين», not «2 محاولة». The evidence behind the sentence is unchanged.
        assertTrue(verdict.because!!.contains("محاولتين"))
    }

    @Test
    fun oneMissAndThreeRefusalsStillIsNotEnoughToBlameThePicture() {
        // One real miss is not a history; the refusals beside it are looks, not evidence about the
        // picture, so the sum that earns "get a new picture" must not reach two on their back.
        val text = listOf(
            ambiguous(), ambiguous(), ambiguous(),
            RunLedger.line(4L, "rowpath:event-1", "s1", 2, Match(1, 2, 3, 4, 0.71, 0.2, templateScale = 1f), 0.86, 800, "timeout")
        ).joinToString("\n")
        val health = AttemptHistory.healthOf(AttemptHistory.parseAll(text))["s1"]!!
        assertEquals(1, health.misses)
        assertEquals(3, health.refusals)
        assertFalse(ThresholdPolicy.judge(health, 0.86).needsRecut)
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

    @Test
    fun aTextHitIsCountedButNeverAsAMeasurement() {
        // A text hit is written with a score of 1.0 because the line needs a number, not because a
        // picture produced one. Counted among the hits it flatters every figure a threshold is judged
        // by, and a step whose picture has never matched looks healthy. The lines here are built with
        // the runner's own vocabulary - found:exact, found:text - so this fails the day those words
        // change rather than quietly reading them as something else.
        val text = listOf(
            RunLedger.line(1L, "rowpath:event-1", "s1", 1, Match(x = 1, y = 2, width = 3, height = 4, score = 0.9, runnerUp = 0.4, templateScale = 1f), 0.86, 800, "found:exact"),
            RunLedger.line(2L, "rowpath:event-1", "s1", 2, Match(x = 1, y = 2, width = 3, height = 4, score = 1.0, runnerUp = -1.0, templateScale = 1f), 0.86, 800, "found:text")
        ).joinToString("\n")
        val health = AttemptHistory.healthOf(AttemptHistory.parseAll(text))["s1"]!!
        assertEquals("both are hits", 2, health.hits)
        assertEquals("one of them measured by the picture", 1, health.exactHits)
        assertEquals("one of them by the tree's words", 1, health.textHits)
        assertEquals("and the floor is the picture's score, not the synthetic 1.0", 0.9, health.worstHit, 1e-9)
        assertFalse(health.neverScored)
    }
}
