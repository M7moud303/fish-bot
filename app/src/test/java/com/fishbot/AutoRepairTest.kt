package com.fishbot

import com.fishbot.record.AutoRepair
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When the app may replace a step's picture without him.
 *
 * The rule is deliberately strict, and every strictness is a way a wrong tap could happen: the entry
 * picture is how the row is recognised, one failure is a busy screen, a flat crop matches everything,
 * and a crop that never appears again is something that was passing through.
 */
class AutoRepairTest {

    private fun evidence(
        failures: Int = 2,
        stepIndex: Int = 1,
        score: Double = 0.52,
        contrast: Double = 20.0,
        seen: Int = 3,
        hasPicture: Boolean = true
    ) = AutoRepair.Evidence(
        failures = failures,
        stepIndex = stepIndex,
        candidateScore = score,
        candidateContrast = contrast,
        seenOnFrames = seen,
        hasPicture = hasPicture
    )

    @Test
    fun twoFailuresAndACandidateThatKeepsShowingIsRepaired() {
        val verdict = AutoRepair.decide(evidence(), threshold = 0.86)
        assertTrue("this is the case the whole thing exists for", verdict is AutoRepair.Verdict.Replace)
        assertTrue((verdict as AutoRepair.Verdict.Replace).because.contains("مرات"))
    }

    @Test
    fun theEntryPictureIsNeverReplaced() {
        val verdict = AutoRepair.decide(evidence(stepIndex = 0), threshold = 0.86)
        assertTrue("how the row is recognised is his decision", verdict is AutoRepair.Verdict.Never)
    }

    @Test
    fun oneFailureIsNotEnough() {
        assertTrue(AutoRepair.decide(evidence(failures = 1), threshold = 0.86) is AutoRepair.Verdict.Wait)
    }

    @Test
    fun aCandidateThatOnlyShowedOnceIsNotEnough() {
        // Seen on the frame it was cut from and no other: something passing through, not the control.
        assertTrue(AutoRepair.decide(evidence(seen = 1), threshold = 0.86) is AutoRepair.Verdict.Wait)
    }

    @Test
    fun aWorkingPictureIsNeverReplaced() {
        // The candidate already matches at the step's own threshold: the failure was the screen, and
        // replacing a picture that works would be the app undoing a good teach.
        val verdict = AutoRepair.decide(evidence(score = 0.88), threshold = 0.86)
        assertTrue(verdict is AutoRepair.Verdict.Never)
    }

    @Test
    fun aFlatOrUnrelatedCropIsNeverUsed() {
        assertTrue(
            "no contrast is not a picture of anything",
            AutoRepair.decide(evidence(contrast = 2.0), threshold = 0.86) is AutoRepair.Verdict.Never
        )
        assertTrue(
            "and a region that is not the control is worse than the picture it would replace",
            AutoRepair.decide(evidence(score = 0.30), threshold = 0.86) is AutoRepair.Verdict.Never
        )
    }

    @Test
    fun aStepWithNoPictureIsRetaughtNotRepaired() {
        val verdict = AutoRepair.decide(evidence(hasPicture = false), threshold = 0.86)
        assertTrue(verdict is AutoRepair.Verdict.Never)
    }

    @Test
    fun theStepThresholdIsWhatMakesAPictureBroken() {
        // The same candidate at the same score: broken at a strict threshold, not broken at a loose one.
        assertTrue(AutoRepair.decide(evidence(score = 0.52), threshold = 0.56) is AutoRepair.Verdict.Replace)
        assertTrue(AutoRepair.decide(evidence(score = 0.52), threshold = 0.50) is AutoRepair.Verdict.Never)
        assertEquals(0.45, AutoRepair.RECOGNISABLE, 1e-9)
    }
}
