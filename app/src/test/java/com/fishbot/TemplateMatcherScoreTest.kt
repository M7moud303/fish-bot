package com.fishbot

import com.fishbot.record.MatchThreshold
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


    /**
     * Each output pixel is the mean of the source pixels it covers.
     *
     * The search used to shrink with Bitmap.createScaledBitmap(..., false), which keeps one pixel
     * out of every block: at 3.5 x 3.5 per output pixel that is a different pixel in the screen than
     * in the picture cut from it, and the two then disagree about a screen they share.
     */
    @Test
    fun theShrinkAveragesThePixelsEachOutputPixelCovers() {
        val w = 4
        val h = 4
        val px = IntArray(w * h) { i -> i * 0x010101 } // grey i, so brightness(i) == i
        val out = TemplateMatcher.shrinkBright(px, w, h, 2, 2)
        // (0+1+4+5)/4, (2+3+6+7)/4, (8+9+12+13)/4, (10+11+14+15)/4
        assertEquals(listOf(2, 4, 10, 12), out.toList())
    }

    @Test
    fun theShrinkLeavesNoSourcePixelOut() {
        // 7 pixels to 2: the cells are 3 and 4 wide, so every pixel is counted once and none is
        // dropped - a shrink that keeps one pixel per cell would see 2 of the 7.
        val px = IntArray(7) { i -> if (i < 3) 0 else 200 * 0x010101 }
        val out = TemplateMatcher.shrinkBright(px, 7, 1, 2, 1)
        assertEquals(0, out[0])
        assertEquals(200, out[1])
    }

    /**
     * A picture cut out of a frame, shrunk the way the search shrinks the frame, is still the best
     * thing on that frame.
     *
     * This is the test the resampling would have failed. The button carries one-pixel hatching, and
     * keeping one pixel in 3.5 threw away a different pixel in the screen than in the picture: the
     * picture of its own frame scored 0.68 against a 0.86 threshold, so every step on a textured
     * button timed out and the event was benched. On his own frame the same measurement was 0.859
     * before the shrink and 0.979 after.
     */
    @Test
    fun aPictureCutFromAFrameIsFoundOnThatFrame() {
        val w = 640
        val h = 288
        val frame = IntArray(w * h) { 30 }
        val bx = 400
        val by = 220
        val bw = 76
        val bh = 34
        for (y in by until by + bh) for (x in bx until bx + bw) frame[y * w + x] = 70
        for (y in by + 4 until by + 14) for (x in bx + 4 until bx + 72) if (x % 2 == 0) frame[y * w + x] = 205
        for (y in by + 18 until by + 26) for (x in bx + 6 until bx + 70) frame[y * w + x] = 150

        val crop = IntArray(bw * bh) { i -> frame[(by + i / bw) * w + bx + i % bw] }

        // The sizes the search uses: the frame to its working width, the picture to its share of it.
        val scale = 180f / w
        val dw = 180
        val dh = (h * scale).toInt()
        val tw = (bw * scale).toInt()
        val th = (bh * scale).toInt()
        val shrunkFrame = TemplateMatcher.shrinkBright(frame, w, h, dw, dh)
        val shrunkCrop = TemplateMatcher.shrinkBright(crop, bw, bh, tw, th)
        val sampled = TemplateMatcher.sample(shrunkCrop, tw, th)
        var mean = 0.0
        for (v in sampled) mean += v
        mean /= sampled.size
        val e = energy(sampled, mean)

        val wantX = (bx * scale).toInt()
        val wantY = (by * scale).toInt()
        var best = -1.0
        var bestX = -1
        var bestY = -1
        for (y in (wantY - 4)..(wantY + 4)) {
            for (x in (wantX - 4)..(wantX + 4)) {
                val score = TemplateMatcher.scoreAt(shrunkFrame, dw, sampled, mean, e, tw, th, x, y)
                if (score > best) {
                    best = score
                    bestX = x
                    bestY = y
                }
            }
        }
        assertTrue("a picture of its own frame has to clear the step threshold: $best", best > MatchThreshold.STEP + 0.05)
        assertTrue("found at ($bestX,$bestY), cut from ($wantX,$wantY)", kotlin.math.abs(bestX - wantX) <= 4)
        assertTrue("found at ($bestX,$bestY), cut from ($wantX,$wantY)", kotlin.math.abs(bestY - wantY) <= 4)
    }


    /**
     * A picture taught on a button that carries a count, found on a frame where the count differs.
     *
     * The number is different on every run, so a picture of the whole button is a picture of that
     * second. With the number's pixels excluded the button is the same button; without them the
     * score falls away and the step times out, which is the second reason a teach "stops working".
     */
    @Test
    fun aCountThatChangedDoesNotLoseTheButton() {
        val w = 120
        val h = 80
        val pw = 60
        val ph = 40
        val atX = 20
        val atY = 10
        val taught = IntArray(pw * ph) { grey(90) }
        val onScreen = IntArray(pw * ph) { grey(90) }
        // The button's own shape, which does not change: an edge and a label bar.
        for (y in 0 until ph) for (x in 0 until pw) {
            if (x < 2 || y < 2 || x >= pw - 2 || y >= ph - 2) {
                taught[y * pw + x] = grey(205)
                onScreen[y * pw + x] = grey(205)
            }
        }
        for (y in 30 until 36) for (x in 6 until 54) {
            taught[y * pw + x] = grey(160)
            onScreen[y * pw + x] = grey(160)
        }
        for (y in 12 until 28) {
            for (x in 16 until 44) {
                taught[y * pw + x] = grey(210)     // the count as it was taught: 4
                onScreen[y * pw + x] = grey(50)    // the count on the run: 5
            }
        }
        val screen = IntArray(w * h) { grey(90) }
        for (y in 0 until ph) for (x in 0 until pw) screen[(atY + y) * w + atX + x] = onScreen[y * pw + x]

        fun score(keep: BooleanArray?): Double {
            val sampled = TemplateMatcher.sample(taught, pw, ph)
            val wanted = if (keep == null) sampled.size else keep.count { it }
            var mean = 0.0
            for (k in sampled.indices) if (keep == null || keep[k]) mean += sampled[k]
            mean /= wanted
            var e = 0.0
            for (k in sampled.indices) if (keep == null || keep[k]) e += (sampled[k] - mean) * (sampled[k] - mean)
            return TemplateMatcher.scoreAt(screen, w, sampled, mean, e, pw, ph, atX, atY, keep)
        }

        val whole = score(null)
        // The count is masked out, and the plate around it is not.
        val keep = BooleanArray(sampled2Size(pw, ph)) { true }
        var i = 0
        var y = 0
        while (y < ph) {
            var x = 0
            while (x < pw) {
                if (x >= 16 && x < 44 && y >= 12 && y < 28) keep[i] = false
                i++
                x += 2
            }
            y += 2
        }
        val masked = score(keep)
        assertTrue("a whole-button picture of a count it no longer shows has to fall away: $whole", whole < MatchThreshold.STEP)
        assertTrue("with the count excluded the button is still the button: $masked", masked > 0.99)
    }

    private fun sampled2Size(tw: Int, th: Int): Int {
        var n = 0
        var y = 0
        while (y < th) {
            var x = 0
            while (x < tw) {
                n++
                x += step
            }
            y += step
        }
        return n
    }

    private fun grey(v: Int): Int = (v shl 16) or (v shl 8) or v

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

    @Test
    fun aWindowWithAFractionOfTheContrastIsNotAWeakMatchItIsNoMatch() {
        // The score divides by the window's own deviation, so a window holding a tenth of the picture's
        // contrast is rescaled to full contrast - and then any two faint patterns correlate perfectly.
        // Measured by the recognition track: 1.000 at the true place and 0.998 at a decoy on a mask
        // that kept 3% of the contrast. No threshold can separate those, so the placement is refused
        // before a score is computed at all.
        val pw = 30
        val ph = 30
        val p = pattern(pw, ph)
        val sampled = TemplateMatcher.sample(p, pw, ph)
        var mean = 0.0
        for (v in sampled) mean += v
        mean /= sampled.size
        val e = energy(sampled, mean)

        // The same pattern, drawn a tenth as hard, around a mid grey.
        val faint = IntArray(pw * ph) { i -> (128 + (p[i] - 128) * 0.3).toInt() }
        val faintScreen = screen(180, 180, 40, 60, faint, pw, ph)
        assertEquals(
            "a tenth of the contrast is refused, not scored low",
            -1.0,
            TemplateMatcher.scoreAt(faintScreen, 180, sampled, mean, e, pw, ph, 40, 60),
            1e-9
        )

        // The same pattern at three times the contrast is still the picture, and still scores.
        val strong = IntArray(pw * ph) { i -> (128 + (p[i] - 128) * 3).toInt().coerceIn(0, 255) }
        val strongScreen = screen(180, 180, 40, 60, strong, pw, ph)
        val score = TemplateMatcher.scoreAt(strongScreen, 180, sampled, mean, e, pw, ph, 40, 60)
        assertTrue("ten times the contrast scores normally: $score", score > 0.9)
    }
}
