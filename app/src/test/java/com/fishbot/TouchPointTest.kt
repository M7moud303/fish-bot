package com.fishbot

import com.fishbot.record.FlowStep
import com.fishbot.record.Match
import com.fishbot.record.TouchPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/**
 * Where the press lands inside the matched box.
 *
 * The units are the whole test: pressX is a screen pixel from teach time, matchX is the box's centre as
 * a fraction of the frame, and the frame the box was found on has its own width. Building the offset out
 * of two of those three made every press land on the geometric centre, and building it out of the teach
 * frame's width instead of the run frame's put a correct press outside its own box whenever his phone
 * captured at one size while teaching and another while playing - which it does: 540, 720 and 640.
 */
class TouchPointTest {

    /** A match of a 74 px box at x 150, y 200, in the run frame's pixels. */
    private fun match(w: Int = 74, h: Int = 74, x: Int = 150, y: Int = 200) =
        Match(x = x, y = y, width = w, height = h, score = 0.95)

    /**
     * A step taught at [teachFrame] wide, captured at [teachScale] screen pixels per frame pixel.
     *
     * [offsetX] is how far right of the box's centre he pressed, in teach-frame pixels, so the press is
     * stored the way the recorder stores it: a screen pixel.
     */
    private fun step(
        matchX: Float,
        matchY: Float,
        teachFrame: Int,
        teachScale: Float,
        offsetX: Float = 0f
    ): FlowStep {
        val pressCaptureX = matchX * teachFrame + offsetX
        val pressCaptureY = matchY * teachFrame
        return FlowStep(
            id = "s1",
            image = "",
            action = com.fishbot.record.StepAction.TAP,
            timeoutMs = 15_000L,
            fallback = com.fishbot.record.StepFallback.RETRY,
            pressX = pressCaptureX * teachScale,
            pressY = pressCaptureY * teachScale,
            matchX = matchX,
            matchY = matchY,
            frameWidth = teachFrame,
            frameHeight = teachFrame
        )
    }

    private val steady = object : Random() {
        override fun nextGaussian(): Double = 0.0
        override fun nextFloat(): Float = 0.5f
    }

    @Test
    fun theTaughtOffsetIsAppliedInThisFramesPixels() {
        // Box 200 wide at x 150: centre 250. He pressed 40 frame pixels right of it, in a 360 frame at
        // scale 3, and the run is the same frame: the press is 250 + 40.
        val point = TouchPoint.inside(
            match(w = 200), step(matchX = 0.5f, matchY = 0.5f, teachFrame = 360, teachScale = 3f, offsetX = 40f),
            scale = 3f, rnd = steady, frameWidth = 360f, frameHeight = 360f
        )
        assertEquals(290f * 3f, point.first, 0.5f)
        // The box is 74 tall at y 200, so its centre is 237 - and he pressed at that centre.
        assertEquals(237f * 3f, point.second, 0.5f)
    }

    @Test
    fun theSamePressTaughtAt720AndRunAt540LandsOnTheSameScreenPoint() {
        // Taught on a 720 frame with the screen at 1080 (scale 1.5), pressed 30 frame pixels right of the
        // centre: 45 screen pixels right of it. Played at 540 (scale 2) that is 22.5 frame pixels, and the
        // press must still be the same 45 screen pixels from the centre - today it is the centre itself.
        val taught = step(matchX = 0.5f, matchY = 0.5f, teachFrame = 720, teachScale = 1.5f, offsetX = 30f)
        val atTeachWidth = TouchPoint.inside(
            match(w = 200), taught, scale = 1.5f, rnd = steady, frameWidth = 720f, frameHeight = 720f
        )
        val atNarrower = TouchPoint.inside(
            match(w = 200), taught, scale = 2f, rnd = steady, frameWidth = 540f, frameHeight = 540f
        )
        val centreScreenX = 250f * 1.5f
        assertEquals(45f, atTeachWidth.first - centreScreenX, 0.5f)
        assertEquals(45f, atNarrower.first - 250f * 2f, 0.5f)
    }

    @Test
    fun atTheTaughtWidthTheNumbersAreTheOnesItAlwaysMeant() {
        // The case the old arithmetic got right: the two widths agree, so 30 frame pixels stay 30.
        val point = TouchPoint.inside(
            match(w = 200), step(matchX = 0.5f, matchY = 0.5f, teachFrame = 720, teachScale = 1.5f, offsetX = 30f),
            scale = 1.5f, rnd = steady, frameWidth = 720f, frameHeight = 720f
        )
        assertEquals((250f + 30f) * 1.5f, point.first, 0.5f)
    }

    @Test
    fun aStepWithNoRecordedBoxPositionKeepsTheCentre() {
        // matchX is zero when the step carries no box position, which is the case that must not aim.
        val point = TouchPoint.inside(
            match(), step(matchX = 0f, matchY = 0f, teachFrame = 360, teachScale = 3f),
            scale = 3f, rnd = steady, frameWidth = 360f, frameHeight = 360f
        )
        assertEquals(187f * 3f, point.first, 0.5f)
    }

    @Test
    fun anUnknownRunFrameKeepsTheCentre() {
        // Nothing measured about the frame the box was found on: the centre is the honest answer.
        val point = TouchPoint.inside(
            match(), step(matchX = 0.5f, matchY = 0.5f, teachFrame = 360, teachScale = 3f, offsetX = 40f),
            scale = 3f, rnd = steady
        )
        assertEquals(187f * 3f, point.first, 0.5f)
    }

    @Test
    fun anOffsetWiderThanTheBoxIsStillRefused() {
        // A stored position from another screen: further from the centre than the box is wide.
        val point = TouchPoint.inside(
            match(), step(matchX = 0.5f, matchY = 0.5f, teachFrame = 360, teachScale = 3f, offsetX = 500f),
            scale = 3f, rnd = steady, frameWidth = 360f, frameHeight = 360f
        )
        assertEquals(187f * 3f, point.first, 0.5f)
    }

    @Test
    fun theOffsetNeverPutsThePressOnTheRim() {
        val point = TouchPoint.inside(
            match(), step(matchX = 0.5f, matchY = 0.5f, teachFrame = 360, teachScale = 3f, offsetX = 40f),
            scale = 3f, rnd = steady, frameWidth = 360f, frameHeight = 360f
        )
        val captureX = point.first / 3f
        assertTrue("inside the inner seventy percent", captureX in (150f + 74f * 0.15f)..(150f + 74f * 0.85f))
    }
}
