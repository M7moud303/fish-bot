package com.fishbot

import com.fishbot.record.TemplateMatcher
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * The precomputed sums have to give the same answer as the plain loop, exactly enough that a score
 * is the same score.
 *
 * The walk compares a patch at every position and used to make two passes over it - one for the sum
 * and the sum of squares, one for the dot product. The first pass is now four reads from a lattice
 * built once per screen. The arithmetic is the same arithmetic in a different order, so any
 * difference is a bug, not a rounding: the tolerance here is 1e-9 on a score that lives in -1..1.
 *
 * The mask case and a patch that does not sit on the lattice both fall back to the loop, and both are
 * checked here too, because a fallback that quietly does something else is worse than no lattice.
 */
class ScoreAtLatticeTest {

    private val step = 2

    /** The loop the walk used to run, kept here as the answer the lattice has to match. */
    private fun slow(
        screen: IntArray,
        screenWidth: Int,
        sampled: IntArray,
        templateMean: Double,
        templateEnergy: Double,
        tw: Int,
        th: Int,
        x: Int,
        y: Int,
        keep: BooleanArray?
    ): Double {
        if (sampled.isEmpty() || templateEnergy <= 0.0) return -1.0
        val wanted = if (keep == null) sampled.size else keep.count { it }
        var sum = 0.0
        var sumSq = 0.0
        var count = 0
        var ti = 0
        var y2 = 0
        while (y2 < th) {
            var x2 = 0
            while (x2 < tw) {
                if (keep == null || keep[ti]) {
                    val v = screen[(y + y2) * screenWidth + (x + x2)].toDouble()
                    sum += v
                    sumSq += v * v
                    count++
                }
                ti++
                x2 += step
            }
            y2 += step
        }
        if (count == 0 || count != wanted) return -1.0
        val mean = sum / count
        val variance = sumSq / count - mean * mean
        if (variance <= 1.0) return -1.0
        var dot = 0.0
        ti = 0
        y2 = 0
        while (y2 < th) {
            var x2 = 0
            while (x2 < tw) {
                if (keep == null || keep[ti]) {
                    dot += (screen[(y + y2) * screenWidth + (x + x2)] - mean) * (sampled[ti] - templateMean)
                }
                ti++
                x2 += step
            }
            y2 += step
        }
        return dot / kotlin.math.sqrt(templateEnergy * (sumSq - count * mean * mean))
    }

    @Test
    fun theLatticeScoresWhatTheLoopScores() {
        val random = Random(20261227)
        val gw = 180
        val gh = 101
        val grid = IntArray(gw * gh) { random.nextInt(0, 256) }
        val lattice = TemplateMatcher.Lattice.of(grid, gw, gh)
        assertTrue("no lattice was built", lattice != null)

        var compared = 0
        repeat(400) {
            // Sizes the walk really uses: a picture shrunk to something between 3 and 60 grid pixels.
            val tw = random.nextInt(3, 60)
            val th = random.nextInt(3, 60)
            val nx = (tw + step - 1) / step
            val ny = (th + step - 1) / step
            val sampled = IntArray(nx * ny) { random.nextInt(0, 256) }
            val tMean = sampled.average()
            var tEnergy = 0.0
            for (v in sampled) tEnergy += (v - tMean) * (v - tMean)
            if (tEnergy <= 0.0) return@repeat
            val x = random.nextInt(0, gw - tw + 1)
            val y = random.nextInt(0, gh - th + 1)
            val want = slow(grid, gw, sampled, tMean, tEnergy, tw, th, x, y, null)
            val got = TemplateMatcher.scoreAt(grid, gw, sampled, tMean, tEnergy, tw, th, x, y, null, lattice, -1)
            assertTrue(
                "at ($x,$y) size ${tw}x$th: loop $want, lattice $got",
                kotlin.math.abs(want - got) <= 1e-9
            )
            compared++
        }
        assertTrue("nothing was compared", compared > 300)
    }

    @Test
    fun aMaskedPatchStillTakesTheLoop() {
        // With a mask the patch has holes, and a rectangle of sums cannot represent it: the lattice
        // must be ignored, not used as an approximation.
        val random = Random(77)
        val gw = 180
        val gh = 101
        val grid = IntArray(gw * gh) { random.nextInt(0, 256) }
        val lattice = TemplateMatcher.Lattice.of(grid, gw, gh)
        val tw = 40
        val th = 30
        val nx = (tw + step - 1) / step
        val ny = (th + step - 1) / step
        val sampled = IntArray(nx * ny) { random.nextInt(0, 256) }
        val keep = BooleanArray(nx * ny) { random.nextInt(0, 3) != 0 }
        val tMean = sampled.filterIndexed { i, _ -> keep[i] }.average()
        var tEnergy = 0.0
        for (i in sampled.indices) if (keep[i]) tEnergy += (sampled[i] - tMean) * (sampled[i] - tMean)
        val x = 40
        val y = 20
        val want = slow(grid, gw, sampled, tMean, tEnergy, tw, th, x, y, keep)
        val got = TemplateMatcher.scoreAt(
            grid, gw, sampled, tMean, tEnergy, tw, th, x, y, keep, lattice, keep.count { it }
        )
        assertTrue("masked: loop $want, lattice $got", kotlin.math.abs(want - got) <= 1e-9)
    }

    @Test
    fun aPatchOffTheLatticeTakesTheLoop() {
        // The walk only ever starts on the lattice, but a caller that hands an odd position must get
        // the right answer rather than a rectangle that starts half a step away.
        val random = Random(9)
        val gw = 180
        val gh = 101
        val grid = IntArray(gw * gh) { random.nextInt(0, 256) }
        val lattice = TemplateMatcher.Lattice.of(grid, gw, gh)
        val tw = 21
        val th = 21
        val nx = (tw + step - 1) / step
        val ny = (th + step - 1) / step
        val sampled = IntArray(nx * ny) { random.nextInt(0, 256) }
        val tMean = sampled.average()
        var tEnergy = 0.0
        for (v in sampled) tEnergy += (v - tMean) * (v - tMean)
        val want = slow(grid, gw, sampled, tMean, tEnergy, tw, th, 41, 31, null)
        val got = TemplateMatcher.scoreAt(grid, gw, sampled, tMean, tEnergy, tw, th, 41, 31, null, lattice, -1)
        assertTrue("odd position: loop $want, lattice $got", kotlin.math.abs(want - got) <= 1e-9)
    }
}
