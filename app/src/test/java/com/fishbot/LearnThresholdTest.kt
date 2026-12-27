package com.fishbot

import com.fishbot.learn.AttemptHistory
import com.fishbot.learn.AttemptHistory.Health
import com.fishbot.learn.ThresholdPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The only threshold change this app may suggest: a stricter one, or none.
 *
 * A stale picture is not rescued by a lower number - after a reskin the old template scored 0.53 to
 * 0.59, and six hundredths under that it matched a different item and clicked it. So these tests are
 * mostly about what the policy refuses.
 */
class LearnThresholdTest {

    private fun health(
        hits: List<Double>,
        misses: List<Double>,
        unscored: Int = 0,
        stepId: String = "step-1"
    ): Health {
        val attempts = hits.map { AttemptHistory.Attempt(stepId, it, null, 0.86, "found") } +
            misses.map { AttemptHistory.Attempt(stepId, it, null, 0.86, "timeout") } +
            (1..unscored).map { AttemptHistory.Attempt(stepId, null, null, 0.86, "timeout") }
        return AttemptHistory.health(stepId, attempts)!!
    }

    @Test
    fun twoRunsAreNotEvidence() {
        val verdict = ThresholdPolicy.judge(health(listOf(0.9), listOf(0.85)), current = 0.86)
        assertNull(verdict.proposal)
        assertFalse(verdict.needsRecut)
    }

    @Test
    fun aMissThatCameCloseRaisesTheLine() {
        // Five clean hits at 0.90 or better, and two misses that reached 0.85 under a 0.86 line:
        // the step is drifting, and 0.88 still leaves every real hit two hundredths of room.
        val h = health(listOf(0.95, 0.94, 0.93, 0.94, 0.96), listOf(0.85, 0.84))
        val verdict = ThresholdPolicy.judge(h, current = 0.86)
        val proposal = verdict.proposal!!
        assertEquals(0.88, proposal.to, 1e-9)
        assertEquals(0.86, proposal.from, 1e-9)
        assertFalse(verdict.needsRecut)
    }

    @Test
    fun oneProposalMovesAStepNotAJump() {
        // The misses reach 0.90 under a 0.86 line, so the line wants 0.93; a single proposal may
        // only move four hundredths, so this one stops at 0.90 and the next run can carry on.
        val h = health(listOf(0.98, 0.98, 0.99, 0.98, 0.98), listOf(0.90, 0.89))
        val verdict = ThresholdPolicy.judge(h, current = 0.86)
        assertEquals(0.90, verdict.proposal!!.to, 1e-9)
        assertTrue(verdict.proposal!!.to <= 0.86 + ThresholdPolicy.MAX_STEP + 1e-9)
    }

    @Test
    fun itNeverProposesALowerThreshold() {
        // Every hit is far above the line and the misses are far below it: a lowering would buy
        // nothing and would walk into the band where a stale picture matches the wrong thing.
        val h = health(listOf(0.95, 0.94, 0.96, 0.95, 0.93), listOf(0.60, 0.58))
        val verdict = ThresholdPolicy.judge(h, current = 0.86)
        assertNull(verdict.proposal)
        assertFalse(verdict.needsRecut)
    }

    @Test
    fun whenNoNumberSeparatesThemItAsksForANewPicture() {
        // Misses at 0.86 and a hit at 0.87: the room is one hundredth, and any threshold inside it
        // would sit a hair from both. That is the reskin band, and the answer is a crop, not a number.
        val h = health(listOf(0.87, 0.88, 0.90, 0.87, 0.89), listOf(0.86, 0.865))
        val verdict = ThresholdPolicy.judge(h, current = 0.86)
        assertNull(verdict.proposal)
        assertTrue(verdict.needsRecut)
    }

    @Test
    fun aStepThatNeverMatchedAsksForANewPictureAfterTwoMisses() {
        val h = health(emptyList(), listOf(0.55, 0.52))
        val verdict = ThresholdPolicy.judge(h, current = 0.86)
        assertNull(verdict.proposal)
        assertTrue(verdict.needsRecut)
    }

    @Test
    fun aStepThatNeverRanIsNotJudgedAtAll() {
        val verdict = ThresholdPolicy.judge(health(emptyList(), listOf(0.3)), current = 0.86)
        assertNull(verdict.proposal)
        assertFalse(verdict.needsRecut)
    }

    @Test
    fun theCeilingHoldsEvenWhenTheMissesAreHigher() {
        val h = health(listOf(0.99, 0.99, 0.99, 0.99, 0.99), listOf(0.96, 0.97))
        val verdict = ThresholdPolicy.judge(h, current = 0.95)
        assertNull(verdict.proposal)
        assertTrue(verdict.needsRecut)
    }

    @Test
    fun aStepWhoseTimeoutsCarryNoScoreIsNotJudgedOnInventedNumbers() {
        // Four clean hits, and two timeouts that never said how near they came: there is no miss
        // score to compare with the line, so nothing is proposed and nothing is blamed.
        val h = health(listOf(0.95, 0.94, 0.96, 0.93), emptyList(), unscored = 2)
        val verdict = ThresholdPolicy.judge(h, current = 0.86)
        assertNull(verdict.proposal)
        assertFalse(verdict.needsRecut)
    }

    @Test
    fun aNewPictureTakesTheLineBackToWhatHeTaught() {
        // Raised to 0.92 by drift, then re-cut: the evidence behind the raise was about the old
        // picture, so the line goes back to the taught 0.86 and the new picture starts clean.
        val proposal = ThresholdPolicy.afterNewPicture(from = 0.92, taught = 0.86)!!
        assertEquals(0.86, proposal.to, 1e-9)
        assertEquals(0.92, proposal.from, 1e-9)
    }

    @Test
    fun aStepStillOnItsTaughtNumberIsNotTouchedByANewPicture() {
        assertNull(ThresholdPolicy.afterNewPicture(from = 0.86, taught = 0.86))
    }

    @Test
    fun aStepFoundOnlyThroughTheTreesWordsGetsItsOwnSentence() {
        // Its hits came from the tree's words, so its picture has never been scored: "the picture is
        // wrong" would be a verdict about something no attempt measured, and the sentence it gets is
        // a different one.
        val attempts = (1..3).map { AttemptHistory.Attempt("step-1", 1.0, null, 0.86, "found:text") } +
            (1..3).map { AttemptHistory.Attempt("step-1", 0.5, null, 0.86, "timeout") }
        val health = AttemptHistory.health("step-1", attempts)!!
        assertEquals("three hits", 3, health.hits)
        assertEquals("none of them from a picture", 0, health.exactHits)
        assertEquals(3, health.textHits)
        assertTrue(health.neverScored)
        val verdict = ThresholdPolicy.judge(health, current = 0.86)
        assertNull(verdict.proposal)
        assertFalse("a picture that was never scored is not a picture that failed", verdict.needsRecut)
        assertTrue(
            "and it says so in its own words: ${verdict.because}",
            verdict.because.contains("الشجرة")
        )
    }
}
