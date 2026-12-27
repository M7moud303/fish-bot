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
 * A step knows the size its picture was cut from, and the matcher uses it instead of guessing.
 *
 * The chain guesses the picture's size from six multiples. The real one is the run's capture width
 * divided by the width the picture was taught on - two integers the app holds - and any ratio off the
 * list is a step that cannot match at its own threshold. Taught on a 1280-wide phone and run on a
 * 1080-wide one the ratio is 0.844, and the nearest guesses are 11% and 18% off: the step times out
 * and the event is blamed for a phone change.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class MatcherScaleTest {

    private fun argb(v: Int): Int = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    /** Smooth art: a gradient with a little dither, so a resampled copy still looks like itself. */
    private fun background(w: Int, h: Int): IntArray = IntArray(w * h) { i ->
        val x = i % w
        val y = i / w
        argb(50 + (x * 40) / w + (y * 30) / h + ((x * y) % 7))
    }

    /**
     * The same picture at any size: a checkerboard with a bright square in the middle, drawn in
     * normalised coordinates so the 270px copy and the 120px copy are the same art.
     */
    private fun patch(size: Int): IntArray = IntArray(size * size) { i ->
        val x = i % size
        val y = i / size
        val cell = size / 30
        val checker = 40 + 90 * (((x / cell) + (y / cell)) % 2)
        val mid = size / 2
        val centre = x in (mid - size / 11)..(mid + size / 11) && y in (mid - size / 11)..(mid + size / 11)
        argb(if (centre) 200 else checker)
    }

    private fun paste(p: IntArray, width: Int, atX: Int, atY: Int, art: IntArray, size: Int) {
        for (y in 0 until size) for (x in 0 until size) {
            p[(atY + y) * width + (atX + x)] = art[y * size + x]
        }
    }

    @Test
    fun theKnownSizeFindsWhatTheGuessedSizesMiss() {
        // Taught on a 640-wide capture, run on a 1440-wide one: the picture is 2.25x bigger.
        val runW = 1440
        val runH = 3240
        val size = 270
        val atX = 500
        val atY = 1200
        val px = background(runW, runH)
        paste(px, runW, atX, atY, patch(size), size)
        val screen = Bitmap.createBitmap(px, runW, runH, Bitmap.Config.ARGB_8888)

        val taught = patch((size / 2.25f).toInt())
        val template = Bitmap.createBitmap(taught, taught.size, taught.size, Bitmap.Config.ARGB_8888)

        // The chain guesses 2.0 where the answer is 2.25, and 11% is enough to lose the step.
        val guessed = TemplateMatcher.find(screen, template, 0.86)
        assertTrue("precondition: the guessed sizes are the gap this fixes", guessed == null)

        val exact = TemplateMatcher.findTolerant(screen, template, 0.86, null, 0f, 0f, 2.25f)
        assertTrue("the size the app knows finds it", exact != null)
        val centreX = atX + size / 2f
        val centreY = atY + size / 2f
        // The match is reported on the search grid, so a cell of slop is expected and nothing more.
        assertTrue(
            "and on the picture: got (${exact!!.centerX},${exact.centerY}) want ($centreX,$centreY)",
            abs(exact.centerX - centreX) <= 40f && abs(exact.centerY - centreY) <= 40f
        )
    }

    @Test
    fun aStepWithNoStoredSizeKeepsTodaysChain() {
        // A step taught before the size existed carries 0, and 0 means the chain - which still works
        // for a picture that is the same size as the capture it is looked for in.
        val w = 540
        val h = 1200
        val px = background(w, h)
        paste(px, w, 200, 600, patch(120), 120)
        val screen = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        val taught = patch(120)
        val template = Bitmap.createBitmap(taught, 120, 120, Bitmap.Config.ARGB_8888)

        val found = TemplateMatcher.findTolerant(screen, template, 0.86)
        assertTrue("an old step still matches at its own size", found != null)
        assertTrue(abs(found!!.centerX - 260f) <= 12f)
    }
}
