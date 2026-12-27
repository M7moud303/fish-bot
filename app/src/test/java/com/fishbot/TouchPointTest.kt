package com.fishbot

import com.fishbot.record.FlowStep
import com.fishbot.record.Match
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.record.TouchPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Where inside a matched button the finger lands.
 *
 * Two things are pinned here. A press never lands on the edge of a control, where the neighbour is.
 * And a press is not the same pixel on every run: his own spot when the step carries one, the centre
 * when it does not, always with a little spread - because a step pressed at one exact point, at one
 * exact duration, on every run is the shape of a machine.
 */
class TouchPointTest {

    private fun step(pressX: Float = 0f, pressY: Float = 0f, matchX: Float = 0f, matchY: Float = 0f) =
        FlowStep(
            id = "step-0", image = "p.png", action = StepAction.TAP,
            timeoutMs = 1000L, fallback = StepFallback.STOP,
            matchX = matchX, matchY = matchY, pressX = pressX, pressY = pressY
        )

    private fun match(x: Int = 100, y: Int = 200, w: Int = 200, h: Int = 80) =
        Match(x = x, y = y, width = w, height = h, score = 0.97, runnerUp = 0.4)

    @Test
    fun everyPressStaysInsideTheInnerSeventyPercent() {
        val m = match()
        val rnd = Random(7L)
        repeat(500) {
            val (x, y) = TouchPoint.inside(m, step(), 1f, rnd)
            assertTrue("x=$x is on the rim", x >= m.x + m.width * 0.15f - 0.01f)
            assertTrue("x=$x is on the rim", x <= m.x + m.width * 0.85f + 0.01f)
            assertTrue("y=$y is on the rim", y >= m.y + m.height * 0.15f - 0.01f)
            assertTrue("y=$y is on the rim", y <= m.y + m.height * 0.85f + 0.01f)
        }
    }

    @Test
    fun aPressIsNotTheSamePixelEveryRun() {
        val m = match()
        val rnd = Random(11L)
        val xs = ArrayList<Float>(500)
        repeat(500) { xs.add(TouchPoint.inside(m, step(), 1f, rnd).first) }

        assertTrue("distinct points, not one repeated", xs.toSet().size >= 100)
        val mean = xs.sum() / xs.size
        val sd = sqrt(xs.sumOf { ((it - mean) * (it - mean)).toDouble() } / xs.size).toFloat()
        assertTrue("spread must be visible but not wild: sd=$sd", sd in 2f..10f)
    }

    @Test
    fun hisOwnSpotIsTheAimWhenTheStepCarriesOne() {
        // His finger was 40px right and 10px down of where the picture was found, in capture pixels.
        val m = match()
        val s = step(pressX = 140f, pressY = 210f, matchX = 100f, matchY = 200f)
        val rnd = Random(3L)
        val xs = ArrayList<Float>(500)
        repeat(500) { xs.add(TouchPoint.inside(m, s, 1f, rnd).first) }
        val mean = xs.sum() / xs.size

        assertEquals("the mean sits on his spot, not on the centre", m.centerX + 40f, mean, 2f)
    }

    @Test
    fun aStepWithNoStoredSpotAimsAtTheCentre() {
        val m = match()
        val rnd = Random(5L)
        val xs = ArrayList<Float>(500)
        repeat(500) { xs.add(TouchPoint.inside(m, step(), 1f, rnd).first) }
        val mean = xs.sum() / xs.size

        assertEquals(m.centerX, mean, 2f)
    }

    @Test
    fun aStoredSpotThatIsNotInsideTheBoxIsNotUsed() {
        // A number from another screen: the offset is bigger than the button, so it is not an offset.
        val m = match()
        val rnd = Random(9L)
        val xs = ArrayList<Float>(500)
        repeat(500) { xs.add(TouchPoint.inside(m, step(pressX = 900f, pressY = 900f), 1f, rnd).first) }
        val mean = xs.sum() / xs.size

        assertEquals("the centre, not a guess from a stranger's coordinate", m.centerX, mean, 2f)
        assertTrue("and still inside the box", xs.all { abs(it - m.centerX) < m.width })
    }

    @Test
    fun theAnswerIsInScreenPixelsLikeTheCallSiteExpects() {
        // The capture is half the screen, so a match at 100 capture px is 200 screen px.
        val m = match(x = 100, y = 200)
        val (x, y) = TouchPoint.inside(m, step(), 2f, Random(1L))

        assertTrue("x=$x is a screen coordinate", x in (m.x * 2f)..((m.x + m.width) * 2f))
        assertTrue("y=$y is a screen coordinate", y in (m.y * 2f)..((m.y + m.height) * 2f))
    }

    @Test
    fun aBoxTooSmallToHaveAnInsideGetsTheCentreAndAPixel() {
        val m = match(w = 10, h = 10)
        val rnd = Random(13L)
        repeat(50) {
            val (x, y) = TouchPoint.inside(m, step(), 1f, rnd)
            assertTrue(abs(x - m.centerX) <= 1.01f)
            assertTrue(abs(y - m.centerY) <= 1.01f)
        }
    }
}
