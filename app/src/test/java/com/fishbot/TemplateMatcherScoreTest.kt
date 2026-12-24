package com.fishbot

import com.fishbot.record.TemplateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The arithmetic behind "is this the button I taught".
 *
 * It was wrong for as long as the bot has existed: the score was normalised by the energy of the
 * whole template while the comparison walked a quarter of it in a straight line, so a perfect match
 * topped out around 0.5 against a threshold of 0.86. Every tap step timed out and the event was
 * benched, and it read as a bad teach. Nothing tested the matcher, which is why it survived; every
 * runner test injects a match instead of finding one.
 *
 * These tests are the ones that would have caught it, on plain brightness arrays so they run
 * without a bitmap.
 */
class TemplateMatcherScoreTest {

    private val step = 2

    /** A screen with one small pattern in it, and enough noise elsewhere to be a real search. */
    private fun screen(width: Int, height: Int, atX: Int, atY: Int, pattern: IntArray, pw: Int, ph: Int): IntArray {
        val s = IntArray(width * height) { i -> 40 + ((i * 7) % 60) }
        for (y in 0 until ph) {
            for (x in 0 until pw) {
                s[(atY + y) * width + (atX + x)] = pattern[y * pw + x]
            }
        }
        return s
    }

    private fun pattern(pw: Int, ph: Int): IntArray =
        IntArray(pw * ph) { i -> if ((i % 7) < 3) 220 else 30 }

    private fun energy(sampled: IntArray, mean: Double): Double {
        var e = 0.0
        for (v in sampled) {
            val d = v - mean
            e += d * d
        }
        return e
    }

    @Test
    fun aPerfectPlacementScoresAlmostOne() {
        val pw = 30
        val ph = 30
        val p = pattern(pw, ph)
        val width = 180
        val height = 180
        val s = screen(width, height, 40, 60, p, pw, ph)

        val sampled = TemplateMatcher.sample(p, pw, ph)
        var mean = 0.0
        for (v in sampled) mean += v
        mean /= sampled.size
        val e = energy(sampled, mean)

        val score = TemplateMatcher.scoreAt(s, width, sampled, mean, e, pw, ph, 40, 60)
        assertEquals(1.0, score, 0.001)
        assertTrue("a perfect match has to clear the 0.86 threshold: $score", score > 0.95)
    }

    @Test
    fun aPlacementSomewhereElseScoresLower() {
        val pw = 30
        val ph = 30
        val p = pattern(pw, ph)
        val width = 180
        val height = 180
        val s = screen(width, height, 40, 60, p, pw, ph)

        val sampled = TemplateMatcher.sample(p, pw, ph)
        var mean = 0.0
        for (v in sampled) mean += v
        mean /= sampled.size
        val e = energy(sampled, mean)

        val right = TemplateMatcher.scoreAt(s, width, sampled, mean, e, pw, ph, 40, 60)
        val wrong = TemplateMatcher.scoreAt(s, width, sampled, mean, e, pw, ph, 100, 20)
        assertTrue("the right place must beat the wrong one: $right vs $wrong", right > wrong)
    }

    @Test
    fun theSampledTemplateIsTheWindowTheComparisonWalks() {
        // The whole bug in one assertion: the template's sampled length has to equal the number of
        // pixels the window walk visits, or the dot product and the normaliser are about different
        // pixels.
        val tw = 31
        val th = 27
        val sampled = TemplateMatcher.sample(IntArray(tw * th) { it }, tw, th)
        var walked = 0
        var y = 0
        while (y < th) {
            var x = 0
            while (x < tw) {
                walked++
                x += step
            }
            y += step
        }
        assertEquals(walked, sampled.size)
    }

    @Test
    fun theSampleKeepsTheTemplateInTwoDimensions() {
        // Reading the template linearly takes its first quarter; the sample must follow the same
        // rows and columns the window does.
        val tw = 4
        val th = 4
        val t = IntArray(16) { it }
        val sampled = TemplateMatcher.sample(t, tw, th)
        // Rows 0 and 2, columns 0 and 2: values 0, 2, 8, 10.
        assertEquals(listOf(0, 2, 8, 10), sampled.toList())
    }

    @Test
    fun aFlatTemplateIsNeverFound() {
        val flat = IntArray(30 * 30) { 128 }
        val sampled = TemplateMatcher.sample(flat, 30, 30)
        var mean = 0.0
        for (v in sampled) mean += v
        mean /= sampled.size
        val e = energy(sampled, mean)
        assertEquals(0.0, e, 0.0001)
        val score = TemplateMatcher.scoreAt(IntArray(180 * 180) { 100 }, 180, sampled, mean, e, 30, 30, 0, 0)
        assertTrue(score < 0.0)
    }
}
