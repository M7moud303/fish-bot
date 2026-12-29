package com.fishbot

import com.fishbot.record.canAimAtHisPoint
import com.fishbot.record.FlowStep
import com.fishbot.record.Match
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When a match may be aimed at his own press point, and when it must be pressed at its centre.
 *
 * The fraction is a coordinate of the picture it was measured on. Three things can make that untrue of
 * the box that was found: it was never measured, the find came from the picture's middle 60% rather
 * than the picture, or the control was found by its words instead of its pixels. Each of those aims a
 * press somewhere he did not press, silently.
 */
class AimAtPressPointTest {

    private fun match(width: Int = 100, height: Int = 60, centre: Boolean = false) =
        Match(x = 10, y = 20, width = width, height = height, score = 0.95, fromCentreCrop = centre)

    private fun step(fx: Float = 0.5f, fy: Float = 0.5f) = FlowStep(
        id = "step-1",
        image = "/rows/one.png",
        action = StepAction.TAP,
        timeoutMs = 8000L,
        fallback = StepFallback.RETRY,
        pressFx = fx,
        pressFy = fy
    )

    @Test
    fun `a whole-picture find is aimed at his point`() {
        assertTrue(canAimAtHisPoint(match(), step(), "exact"))
    }

    @Test
    fun `a centre-crop find is pressed at its centre`() {
        // The box describes the picture's middle 60%, not the picture, so the fraction means something
        // else inside it.
        assertFalse(canAimAtHisPoint(match(centre = true), step(), "exact"))
    }

    @Test
    fun `a step with no fraction is pressed at its centre`() {
        assertFalse(canAimAtHisPoint(match(), step(fx = -1f), "exact"))
        assertFalse(canAimAtHisPoint(match(), step(fy = -1f), "exact"))
    }

    @Test
    fun `a find by words is not a picture to aim inside`() {
        assertFalse(canAimAtHisPoint(match(), step(), "text"))
        assertFalse(canAimAtHisPoint(match(), step(), ""))
    }

    @Test
    fun `a degenerate box is not aimed at`() {
        assertFalse(canAimAtHisPoint(match(width = 0), step(), "exact"))
        assertFalse(canAimAtHisPoint(match(height = 0), step(), "exact"))
    }
}
