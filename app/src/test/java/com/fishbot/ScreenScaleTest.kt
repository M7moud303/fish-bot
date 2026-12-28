package com.fishbot

import com.fishbot.record.Match
import com.fishbot.record.TouchPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One factor per axis, because the capture does not shrink the two axes by the same amount.
 *
 * The frame is the screen halved, and its width is then rounded down to a multiple of 16 while its
 * height is left alone: on a 1080x2400 screen the frame is 528x1200, so a frame pixel is 1080/528 =
 * 2.0455 screen pixels across and 2400/1200 = 2.0 down. One factor for both pressed further down than
 * the control the lower down the screen it was - 54 pixels at the bottom of that screen.
 */
class ScreenScaleTest {

    private val screenW = 1080f
    private val screenH = 2400f
    private val frameW = 528f
    private val frameH = 1200f
    private val scaleX = screenW / frameW
    private val scaleY = screenH / frameH

    @Test
    fun theFrameIsNotShrunkByTheSameAmountOnBothAxes() {
        assertEquals(2.0455f, scaleX, 0.0001f)
        assertEquals(2.0f, scaleY, 0.0001f)
        // What one factor did: the bottom of the frame went past the bottom of the screen.
        val oneFactor = 1200f * scaleX
        assertEquals(2454.5f, oneFactor, 0.1f)
        assertTrue("one factor lands off the screen", oneFactor > screenH)
    }

    @Test
    fun aPointAtTheBottomOfTheFrameIsTheBottomOfTheScreen() {
        val (x, y) = TouchPoint.screenPoint(frameW, frameH, scaleX, scaleY)
        assertEquals(screenW, x, 0.01f)
        assertEquals(screenH, y, 0.01f)
    }

    @Test
    fun theMiddleOfTheFrameIsTheMiddleOfTheScreen() {
        val (x, y) = TouchPoint.screenPoint(frameW / 2f, frameH / 2f, scaleX, scaleY)
        assertEquals(screenW / 2f, x, 0.01f)
        assertEquals(screenH / 2f, y, 0.01f)
    }

    @Test
    fun aPressAtTheBottomOfTheScreenStaysOnTheScreen() {
        // The match sits at the bottom of the frame; the press must land inside the screen, not 54
        // pixels below it.
        val match = Match(
            x = 0, y = (frameH - 60).toInt(), width = frameW.toInt(), height = 60,
            score = 0.9, runnerUp = 0.5, templateScale = 1f
        )
        val step = com.fishbot.record.FlowStep(
            id = "s", image = "", action = com.fishbot.record.StepAction.TAP,
            timeoutMs = 1_000L, fallback = com.fishbot.record.StepFallback.STOP
        )
        val (x, y) = TouchPoint.inside(match, step, scaleX, scaleY, java.util.Random(7))
        assertTrue("x on the screen: $x", x in 0f..screenW)
        assertTrue("y on the screen: $y", y in 0f..screenH)
    }

    @Test
    fun noVerticalFactorMeansTheSameOne() {
        val (x, y) = TouchPoint.screenPoint(100f, 200f, 2f, 0f)
        assertEquals(200f, x, 0.01f)
        assertEquals(400f, y, 0.01f)
    }
}
