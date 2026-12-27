package com.fishbot

import com.fishbot.record.MatchThreshold
import com.fishbot.record.TemplateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The half pixel the walk cannot see.
 *
 * The search visits every second pixel, so a picture that starts on an odd pixel is only ever scored
 * one pixel off it. That is not a rounding error on a picture with detail: a button with a line of
 * text, pasted at an odd offset, scored 0.54 to 0.78 on the walk's best placement against 1.000 on
 * the placement it actually sits at, and a step runs at 0.86. A step taught at such a place could not
 * match on any run, and it read as a bad teach.
 *
 * These tests pin the arithmetic on plain brightness arrays, so they run without a bitmap: the walk
 * as the matcher really makes it, then the refinement around its winner.
 */
class MatcherRefineTest {

    private val gw = 180
    private val gh = 400
    private val tw = 55
    private val th = 55

    /** A button as the game draws one: a border, a smooth fill, and a line of text strokes. */
    private val button = IntArray(tw * th) { i ->
        val x = i % tw
        val y = i / tw
        val border = x < 2 || y < 2 || x >= tw - 2 || y >= th - 2
        val text = y in 24..30 && (x / 3) % 3 != 2 && x in 8..(tw - 8)
        when {
            border -> 220
            text -> 40
            else -> 150 + (y - 2) * 60 / (th - 4)
        }
    }

    private val sampled = TemplateMatcher.sample(button, tw, th)

    private val mean: Double = sampled.average()

    private val energy: Double = sampled.fold(0.0) { acc, v -> acc + (v - mean) * (v - mean) }

    /** The screen with the button pasted at one offset, over a background that is not flat. */
    private fun screen(atX: Int, atY: Int): IntArray {
        val s = IntArray(gw * gh) { i -> (i * 13 + (i / gw) * 29) % 256 }
        for (y in 0 until th) {
            for (x in 0 until tw) {
                s[(atY + y) * gw + (atX + x)] = button[y * tw + x]
            }
        }
        return s
    }

    /** The walk exactly as the matcher makes it: every second pixel, nothing in between. */
    private fun walk(s: IntArray): Triple<Double, Int, Int> {
        var best = -1.0
        var bx = 0
        var by = 0
        var y = 0
        while (y <= gh - th) {
            var x = 0
            while (x <= gw - tw) {
                val score = TemplateMatcher.scoreAt(s, gw, sampled, mean, energy, tw, th, x, y)
                if (score > best) {
                    best = score
                    bx = x
                    by = y
                }
                x += 2
            }
            y += 2
        }
        return Triple(best, bx, by)
    }

    private fun refine(s: IntArray, x: Int, y: Int, allowed: (Int, Int) -> Boolean = { _, _ -> true }) =
        TemplateMatcher.refineAround(s, gw, sampled, mean, energy, tw, th, x, y, allowed = allowed)

    @Test
    fun theWalkCannotSeeAPictureOnAnOddPixel() {
        // The precondition the refinement exists for: the placement the picture really sits at is
        // never visited, and the nearest one it can visit is under the threshold a step runs at.
        val s = screen(91, 151)
        val (best, bx, by) = walk(s)
        assertTrue("the walk cannot land on (91,151): it found ($bx,$by)", bx != 91 || by != 151)
        assertTrue(
            "the best placement the walk can reach is under a step's threshold: $best",
            best < MatchThreshold.STEP
        )
    }

    @Test
    fun theNeighboursOfTheWinnerFindThePictureItActuallySitsAt() {
        val s = screen(91, 151)
        val (_, bx, by) = walk(s)
        val fine = refine(s, bx, by)
        assertEquals("the picture is found at the pixel it sits on", 91, fine.x)
        assertEquals(151, fine.y)
        assertEquals("and scores what a perfect placement scores", 1.0, fine.score, 0.001)
        assertTrue("which is over the step threshold", fine.score >= MatchThreshold.STEP)
        assertEquals("eight neighbours, and no more", 8, fine.scored)
    }

    @Test
    fun aPictureOnAnEvenPixelIsLeftWhereItIs() {
        // Nothing about a placement the walk could already reach may move: the refinement may only
        // ever raise a score, never lower one, and it never reports a different position for a
        // picture that was already found.
        val s = screen(90, 152)
        val (best, bx, by) = walk(s)
        assertEquals(90, bx)
        assertEquals(152, by)
        assertEquals(1.0, best, 0.001)
        val fine = refine(s, bx, by)
        assertEquals(90, fine.x)
        assertEquals(152, fine.y)
        assertEquals("the score is not moved", best, fine.score, 1e-9)
    }

    @Test
    fun theRefinementStaysWhereTheSearchWasToldToLook() {
        // The prior is the same test the walk applies. A neighbour outside it is not scored at all,
        // so a refinement can never walk back out of the neighbourhood the caller asked for.
        val s = screen(91, 151)
        val (_, bx, by) = walk(s)
        val fine = refine(s, bx, by) { _, _ -> false }
        assertEquals("nothing outside the allowed neighbourhood is scored", 0, fine.scored)
        assertEquals("and the winner is left as the walk found it", bx, fine.x)
        assertEquals(by, fine.y)
    }
}
