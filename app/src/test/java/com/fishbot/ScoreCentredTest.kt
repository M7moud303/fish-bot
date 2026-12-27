package com.fishbot

import com.fishbot.record.TemplateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * The template's mean-subtracted values are computed once per attempt instead of once per placement.
 *
 * It is the same subtraction, so the score has to be the same score - not "within a tolerance": a
 * different accumulation order would move the last bits, and a matcher that silently scores slightly
 * differently is the kind of change nobody notices until a threshold starts behaving oddly. So this
 * compares the two paths with exact equality, and counts how many pass/fail decisions would have moved
 * at a threshold, which must be none.
 */
class ScoreCentredTest {

    private fun centred(sampled: IntArray, tMean: Double): DoubleArray =
        DoubleArray(sampled.size) { sampled[it] - tMean }

    @Test
    fun theTwoPathsAgreeToTheLastBit() {
        val random = Random(4242)
        val gw = 180
        val gh = 101
        val grid = IntArray(gw * gh) { random.nextInt(0, 256) }
        var compared = 0
        var decisions = 0
        var moved = 0
        repeat(300) {
            val tw = random.nextInt(4, 50)
            val th = random.nextInt(4, 50)
            val nx = (tw + 1) / 2
            val ny = (th + 1) / 2
            val sampled = IntArray(nx * ny) { random.nextInt(0, 256) }
            val tMean = sampled.average()
            var tEnergy = 0.0
            for (v in sampled) tEnergy += (v - tMean) * (v - tMean)
            if (tEnergy <= 0.0) return@repeat
            val x = random.nextInt(0, gw - tw + 1)
            val y = random.nextInt(0, gh - th + 1)
            val inline = TemplateMatcher.scoreAt(grid, gw, sampled, tMean, tEnergy, tw, th, x, y)
            val hoisted = TemplateMatcher.scoreAt(
                grid, gw, sampled, tMean, tEnergy, tw, th, x, y,
                centred = centred(sampled, tMean)
            )
            assertEquals("at ($x,$y) size ${tw}x$th", inline, hoisted, 0.0)
            if (inline >= 0.0) {
                decisions++
                if ((inline >= 0.86) != (hoisted >= 0.86)) moved++
            }
            compared++
        }
        assertTrue("nothing was compared", compared > 200)
        assertTrue("no decision was reachable, so the decision count proves nothing", decisions > 100)
        assertEquals("a threshold decision moved", 0, moved)
    }

    @Test
    fun aMaskedPatchAgreesToo() {
        // With a mask the loop skips samples, and the hoisted array must be indexed by the same
        // position the loop is at, not by the number of kept samples.
        val random = Random(11)
        val gw = 120
        val gh = 80
        val grid = IntArray(gw * gh) { random.nextInt(0, 256) }
        val tw = 31
        val th = 27
        val nx = (tw + 1) / 2
        val ny = (th + 1) / 2
        val sampled = IntArray(nx * ny) { random.nextInt(0, 256) }
        val keep = BooleanArray(nx * ny) { random.nextInt(0, 4) != 0 }
        val tMean = sampled.filterIndexed { i, _ -> keep[i] }.average()
        var tEnergy = 0.0
        for (i in sampled.indices) if (keep[i]) tEnergy += (sampled[i] - tMean) * (sampled[i] - tMean)
        val inline = TemplateMatcher.scoreAt(grid, gw, sampled, tMean, tEnergy, tw, th, 13, 9, keep)
        val hoisted = TemplateMatcher.scoreAt(
            grid, gw, sampled, tMean, tEnergy, tw, th, 13, 9, keep,
            centred = centred(sampled, tMean)
        )
        assertEquals(inline, hoisted, 0.0)
    }

    @Test
    fun aFlatPatchStillScoresMinusOneEitherWay() {
        // The variance floor returns before the dot product, and both paths must return the same -1.
        val grid = IntArray(100 * 100) { 120 }
        val sampled = IntArray(100) { 120 }
        val tMean = 120.0
        assertEquals(
            TemplateMatcher.scoreAt(grid, 100, sampled, tMean, 0.0, 20, 20, 4, 4),
            TemplateMatcher.scoreAt(grid, 100, sampled, tMean, 0.0, 20, 20, 4, 4, centred = DoubleArray(100)),
            0.0
        )
    }
}
