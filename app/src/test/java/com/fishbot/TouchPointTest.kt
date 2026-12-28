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
 * The units are the whole test: pressX is in the frame's pixels, matchX is a fraction of that frame. Read as the
 * same unit, the offset never fits the box and every press went to the geometric centre.
 */
class TouchPointTest {

    /** A match of a 74 px box at x 150, and a step whose press was 40 px right of the box's centre. */
    private fun match(w: Int = 74, h: Int = 74, x: Int = 150, y: Int = 200) =
        Match(x = x, y = y, width = w, height = h, score = 0.95)

    private fun step(matchX: Float, pressX: Float, frameWidth: Int = 360) = FlowStep(
        id = "s1",
        image = "",
        action = com.fishbot.record.StepAction.TAP,
        timeoutMs = 15_000L,
        fallback = com.fishbot.record.StepFallback.RETRY,
        pressX = pressX,
        pressY = 0f,
        matchX = matchX,
        matchY = 0f,
        frameWidth = frameWidth
    )

    private val steady = object : Random() {
        override fun nextGaussian(): Double = 0.0
        override fun nextFloat(): Float = 0.5f
    }

    @Test
    fun `the taught offset is applied, in the units it was stored in`() {
        // matchX 0.5 of a 360 px frame is 180; the press was at 660 / 3 = 220 capture px; the offset is 40.
        val point = TouchPoint.inside(match(w = 200), step(matchX = 0.5f, pressX = 660f), scale = 3f, rnd = steady)
        assertEquals("the box's centre plus forty, in screen pixels", (250f + 40f) * 3f, point.first, 0.5f)
    }

    @Test
    fun `a press taught at the centre stays at the centre`() {
        // matchX 0.5, press at the box's own centre: offset zero.
        val point = TouchPoint.inside(match(), step(matchX = 0.5f, pressX = 555f), scale = 3f, rnd = steady)
        assertEquals("the geometric centre, in screen pixels", 187f * 3f, point.first, 0.5f)
    }

    @Test
    fun `a step with no frame width falls back to the centre`() {
        val point = TouchPoint.inside(match(), step(matchX = 0.5f, pressX = 660f, frameWidth = 0), scale = 3f, rnd = steady)
        assertEquals("nothing measured, nothing moved", 187f * 3f, point.first, 0.5f)
    }

    @Test
    fun `the offset never puts the press on the rim`() {
        val point = TouchPoint.inside(match(), step(matchX = 0.5f, pressX = 660f), scale = 3f, rnd = steady)
        val captureX = point.first / 3f
        assertTrue("inside the inner seventy percent", captureX in (150f + 74f * 0.15f)..(150f + 74f * 0.85f))
    }
}
