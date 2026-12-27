package com.fishbot

import android.graphics.Bitmap
import com.fishbot.record.TemplateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The matcher searches where the step was taught before it searches the whole screen.
 *
 * A game screen holds two copies of the same thing more often than it looks: a school of identical
 * fish, two near-identical cream rows. The walk goes y then x and keeps the first best, so without a
 * prior the answer can be a copy he never pressed - and the run only finds out afterwards, when the
 * wrong thing has been tapped. The prior is the one thing on the step that says which copy was his.
 *
 * What is pinned here is the prior itself: it finds the copy he taught, it falls back to the whole
 * screen when the layout really moved, and it costs a fraction of the walk. Which copy the plain walk
 * happens to take is deliberately NOT asserted: it depends on where each copy falls inside the
 * search grid, and two copies on the same grid alignment tie (measured, not assumed).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class MatcherPriorTest {

    private fun argb(v: Int): Int = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    private fun bitmap(pixels: IntArray, width: Int, height: Int): Bitmap =
        Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)

    /** A smooth background with slow bands, like art rather than per-pixel noise. */
    private fun background(w: Int, h: Int): IntArray = IntArray(w * h) { i ->
        val x = i % w
        val y = i / w
        argb(60 + (x * 30) / w + (y * 25) / h + ((x * y) % 5))
    }

    /** A patch of big blocks, so it survives being averaged down to the search grid. */
    private fun paste(p: IntArray, width: Int, atX: Int, atY: Int, pw: Int, ph: Int) {
        for (y in 0 until ph) {
            for (x in 0 until pw) {
                val v = 30 + 50 * (((x / 10) + (y / 10)) % 4)
                p[(atY + y) * width + (atX + x)] = argb(v)
            }
        }
    }

    @Test
    fun theCopyHeTaughtIsTheOneThePriorFinds() {
        val w = 540
        val h = 1200
        val pw = 60
        val ph = 40
        val px = background(w, h)
        paste(px, w, 42, 81, pw, ph)
        paste(px, w, 420, 900, pw, ph)
        // The second copy carries a different number on its badge, as two real copies would.
        for (yy in 0 until 14) for (xx in 0 until 14) px[(900 + 12 + yy) * w + (420 + 12 + xx)] = argb(230)
        val screen = bitmap(px, w, h)
        val template = Bitmap.createBitmap(screen, 42, 81, pw, ph)

        val taught = TemplateMatcher.findTolerant(
            screen, template, 0.86, null,
            (420 + pw / 2f) / w, (900 + ph / 2f) / h
        )
        assertTrue("the prior finds a copy", taught != null)
        assertEquals("and it is the one under his finger", 420f, taught!!.x.toFloat(), 6f)
        assertEquals(900f, taught.y.toFloat(), 6f)
    }

    @Test
    fun aPriorCostsAFifthOfTheWalkOrLess() {
        val w = 640
        val h = 1440
        val side = 120
        val px = background(w, h)
        paste(px, w, 261, 702, side, side)
        val screen = bitmap(px, w, h)
        val template = Bitmap.createBitmap(screen, 261, 702, side, side)

        TemplateMatcher.find(screen, template, 0.86)
        val whole = TemplateMatcher.lastWalks
        assertTrue("precondition: the whole screen is a real walk", whole > 1000)

        val near = TemplateMatcher.findTolerant(
            screen, template, 0.86, null,
            (261 + side / 2f) / w, (702 + side / 2f) / h
        )
        val walks = TemplateMatcher.lastWalks
        assertTrue("the prior finds it, so the count is the prior's walk", near != null && walks > 0)
        assertTrue(
            "a prior must cost a fifth of the walk or less: whole=$whole near=$walks",
            whole >= walks * 5
        )
    }

    @Test
    fun aPriorThatFindsNothingFallsBackToTheWholeScreen() {
        // A layout that moved further than the radius: the prior finds nothing there and the step
        // still matches where it really is. That fallback is what makes a prior safe to always pass.
        val w = 540
        val h = 1200
        val px = background(w, h)
        paste(px, w, 402, 1002, 60, 40)
        val screen = bitmap(px, w, h)
        val template = Bitmap.createBitmap(screen, 402, 1002, 60, 40)

        val found = TemplateMatcher.findTolerant(
            screen, template, 0.86, null,
            60f / w, 120f / h   // where it used to be
        )
        assertTrue("the step still matches", found != null)
        assertEquals(402f, found!!.x.toFloat(), 6f)
    }
}
