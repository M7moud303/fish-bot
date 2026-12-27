package com.fishbot

import com.fishbot.learn.AttemptHistory
import com.fishbot.learn.StepHealthReport
import com.fishbot.learn.StepHealthReport.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How many of his steps stopped matching, said as one line.
 *
 * The number has to be honest in both directions. Calling a step broken when the app never got a
 * score for it sends him to re-teach something that is fine; staying quiet when six steps lost their
 * pictures leaves him with a mystery. These tests are the line between the two.
 */
class StepHealthReportTest {

    private fun health(
        id: String,
        hits: Int = 0,
        misses: Int = 0,
        unscored: Int = 0,
        worstHit: Double = 0.0,
        bestMiss: Double = 0.0,
        medianHit: Double = 0.0,
        threshold: Double = 0.86
    ) = AttemptHistory.Health(
        stepId = id, hits = hits, misses = misses, unscored = unscored,
        worstHit = worstHit, bestMiss = bestMiss, medianHit = medianHit, lastThreshold = threshold
    )

    @Test
    fun aStepWhosePictureIsGoneIsCounted() {
        // Six scored attempts, none found, the closest 0.55 against 0.86: the picture is not there.
        val report = StepHealthReport.of(
            mapOf("s1" to health("s1", misses = 6, bestMiss = 0.55))
        )
        assertEquals(1, report.changed)
        assertEquals(listOf("s1"), report.changedSteps())
        assertEquals(Verdict.CHANGED, report.lines[0].verdict)
    }

    @Test
    fun aStepThatOnlyTimedOutIsNotCalledBroken() {
        // Three timeouts that never recorded a score: a slow phone looks exactly like this.
        val report = StepHealthReport.of(
            mapOf("s1" to health("s1", unscored = 3))
        )
        assertEquals(0, report.changed)
        assertEquals(Verdict.UNTRIED, report.lines[0].verdict)
        assertEquals("", report.line())
    }

    @Test
    fun oneBadFrameIsNotEvidence() {
        // Two scored misses is not enough to say the picture changed.
        val report = StepHealthReport.of(
            mapOf("s1" to health("s1", misses = 2, bestMiss = 0.40))
        )
        assertEquals(0, report.changed)
        assertEquals(Verdict.UNTRIED, report.lines[0].verdict)
    }

    @Test
    fun aStepThatIsFoundWithRoomIsFine() {
        val report = StepHealthReport.of(
            mapOf("s1" to health("s1", hits = 4, worstHit = 0.95, medianHit = 0.97))
        )
        assertEquals(Verdict.OK, report.lines[0].verdict)
        assertEquals(1, report.ok)
        assertEquals("", report.line())
    }

    @Test
    fun aStepOnTheEdgeIsShakyAndNotBroken() {
        // Found sometimes, missed sometimes, and the miss came within the near band.
        val report = StepHealthReport.of(
            mapOf("s1" to health("s1", hits = 3, misses = 3, worstHit = 0.87, bestMiss = 0.84))
        )
        assertEquals(0, report.changed)
        assertEquals(1, report.shaky)
        assertEquals(Verdict.SHAKY, report.lines[0].verdict)
    }

    @Test
    fun aMissThatCameCloseIsNotAChangedPicture() {
        // Never found, but the best miss was 0.84 against 0.86: the picture is nearly right, so this
        // is not "the update broke it" - it is a threshold or a lighting problem.
        val report = StepHealthReport.of(
            mapOf("s1" to health("s1", misses = 5, bestMiss = 0.84))
        )
        assertEquals(0, report.changed)
        assertEquals(Verdict.SHAKY, report.lines[0].verdict)
    }

    @Test
    fun theLineCountsBrokenStepsAndNothingElse() {
        val report = StepHealthReport.of(
            mapOf(
                "a" to health("a", misses = 6, bestMiss = 0.50),
                "b" to health("b", misses = 6, bestMiss = 0.52),
                "c" to health("c", hits = 5, worstHit = 0.94),
                "d" to health("d"),
                "e" to health("e", misses = 5, bestMiss = 0.83)
            )
        )
        assertEquals(2, report.changed)
        assertEquals(5, report.total)
        assertEquals("2 من 5 خطوة مش بتتطابق بعد التحديث", report.line())
        assertFalse(report.nothingChanged)
    }

    @Test
    fun withNothingBrokenThereIsNothingToSay() {
        val report = StepHealthReport.of(
            mapOf("a" to health("a", hits = 3, worstHit = 0.95), "b" to health("b"))
        )
        assertTrue(report.nothingChanged)
        assertEquals("", report.line())
    }
}
