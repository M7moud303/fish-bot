package com.fishbot

import com.fishbot.record.AskBand
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The middle band: the control is close and in the place it was taught, so the app asks.
 *
 * Every false positive here is a stopped run, and every false negative is a tap on something the app
 * was not sure about - which is worse, because a tap that happens to work teaches the wrong thing.
 */
class AskBandTest {

    private fun unsure(
        score: Double = 0.78,
        threshold: Double = 0.86,
        fx: Float = 0.5f,
        fy: Float = 0.5f,
        taughtX: Float = 0.5f,
        taughtY: Float = 0.5f,
        hasTaught: Boolean = true
    ) = AskBand.unsure(score, threshold, fx, fy, taughtX, taughtY, hasTaught)

    @Test
    fun theControlCloseAndWhereItWasTaughtAsks() {
        assertTrue("0.78 against a 0.86 step, in the right place", unsure())
    }

    @Test
    fun underTheFloorItIsAnOrdinaryMiss() {
        assertFalse("0.69 is noise on any screen", unsure(score = 0.69))
        assertFalse(unsure(score = 0.53))
    }

    @Test
    fun atOrAboveTheThresholdThereIsNothingToAskAbout() {
        assertFalse(unsure(score = 0.86))
        assertFalse(unsure(score = 0.93))
    }

    @Test
    fun aBandScoreSomewhereElseIsNotThisStep() {
        // The best placement on the frame was across the screen: the app is looking at something that is
        // not this step, and asking about it would stop a run for nothing.
        assertFalse(unsure(fx = 0.9f))
        assertFalse(unsure(fy = 0.1f))
    }

    @Test
    fun theEdgeOfTheTaughtPositionStillCounts() {
        assertTrue("inside the tenth of the frame", unsure(fx = 0.5f + AskBand.NEAR - 0.001f))
        assertFalse("outside it", unsure(fx = 0.5f + AskBand.NEAR + 0.001f))
    }

    @Test
    fun aStepWithNoTaughtPositionIsNeverAskedAbout() {
        assertFalse("without a position there is no telling the control from the noise", unsure(hasTaught = false))
    }

    @Test
    fun theThresholdIsTheStepsOwn() {
        // The same score against two steps: the middle band moves with the step, not with the app.
        assertTrue("0.78 is below a 0.86 step", unsure(score = 0.78, threshold = 0.86))
        assertFalse("and at a 0.76 step it matches outright", unsure(score = 0.78, threshold = 0.76))
    }
}
