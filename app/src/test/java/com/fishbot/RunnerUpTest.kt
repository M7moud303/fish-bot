package com.fishbot

import android.graphics.Bitmap
import com.fishbot.record.TemplateMatcher
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * The runner-up is the best placement that is not the winner, and it has to mean that.
 *
 * The number is written to the ledger as "the best score elsewhere", and it is the number any
 * ambiguity gate would be read from. It used to be measured with a test that required all four corners
 * of a coarse cell to be near the winner, so a cell that merely straddled the winner's neighbourhood
 * was counted - and its best placement is usually the winner seen a few pixels over. On a screen with
 * one picture that made the runner-up read as nearly equal to the score, which says "ambiguous" about a
 * screen that is not.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class RunnerUpTest {

    private fun argb(v: Int): Int = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    /** Smooth art, so a score is about the picture and not about a per-pixel coin toss. */
    private fun background(w: Int, h: Int): IntArray = IntArray(w * h) { i ->
        val x = i % w
        val y = i / w
        argb(60 + (x * 30) / w + (y * 25) / h + ((x * y) % 5))
    }

    /** A distinctive picture: a checkerboard with a bright square in the middle. */
    private fun patch(size: Int): IntArray = IntArray(size * size) { i ->
        val x = i % size
        val y = i / size
        val cell = (size / 12).coerceAtLeast(1)
        val checker = 40 + 90 * (((x / cell) + (y / cell)) % 2)
        val mid = size / 2
        val centre = x in (mid - size / 9)..(mid + size / 9) && y in (mid - size / 9)..(mid + size / 9)
        argb(if (centre) 200 else checker)
    }

    private fun paste(p: IntArray, width: Int, atX: Int, atY: Int, art: IntArray, size: Int) {
        for (y in 0 until size) for (x in 0 until size) p[(atY + y) * width + (atX + x)] = art[y * size + x]
    }

    @Test
    fun onePictureOnAScreenHasNoRival() {
        // Grid-aligned positions, so the score is about the picture and not about where it fell.
        val w = 540
        val h = 1200
        val side = 120
        val px = background(w, h)
        paste(px, w, 201, 600, patch(side), side)
        val screen = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        val art = patch(side)
        val template = Bitmap.createBitmap(art, side, side, Bitmap.Config.ARGB_8888)

        val found = TemplateMatcher.find(screen, template, 0.86)
        assertTrue("precondition: the picture is found", found != null)
        assertTrue(
            "one picture must not read as two: score=${found!!.score} runnerUp=${found.runnerUp}",
            found.runnerUp < found.score - 0.05
        )
    }

    @Test
    fun twoIdenticalCopiesStillReadAsAmbiguous() {
        val w = 540
        val h = 1200
        val side = 120
        val art = patch(side)
        val px = background(w, h)
        paste(px, w, 42, 81, art, side)
        paste(px, w, 360, 900, art, side)
        val screen = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        val template = Bitmap.createBitmap(art, side, side, Bitmap.Config.ARGB_8888)

        val found = TemplateMatcher.find(screen, template, 0.86)
        assertTrue("precondition: a copy is found", found != null)
        assertTrue(
            "a real twin is the one case that must read as ambiguous: " +
                "score=${found!!.score} runnerUp=${found.runnerUp}",
            abs(found.runnerUp - found.score) < 0.05
        )
    }
}
