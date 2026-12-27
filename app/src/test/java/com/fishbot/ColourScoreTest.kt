package com.fishbot

import android.graphics.Bitmap
import android.graphics.Color
import com.fishbot.record.Match
import com.fishbot.record.MatchThreshold
import com.fishbot.record.TemplateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The brightness score is blind to colour: it subtracts the mean and divides by the standard
 * deviation, so a change of the form a*x+b scores exactly 1.0. A gold coin and a silver one of the
 * same brightness are the same picture to it, and the winner is then decided by position.
 *
 * These are the cases the second number has to get right: the same crop passes, the same crop with
 * its two colours swapped for two others of identical brightness is refused, a global tint still
 * passes, and a flat crop is a pass because a plane with no contrast has no opinion to give.
 *
 * The fixture is built here rather than read from the app's assets: the two colours are chosen so
 * that they have the same brightness to the byte, which is what makes the grey score identical on
 * both sides and leaves colour as the only thing that changed.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ColourScoreTest {

    /** Two colours with the same brightness: 0.299*200+0.587*130+0.114*30 == 0.299*200+0.587*119+0.114*89. */
    private val gold = Color.rgb(200, 130, 30)
    private val blue = Color.rgb(200, 119, 89)

    private fun crop(a: Int, b: Int, size: Int = 48): Bitmap {
        val bm = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        for (y in 0 until size) {
            for (x in 0 until size) {
                // A shape with both flat areas and an edge, the way a control looks: a filled disc on
                // a field, not noise.
                val inside = (x - size / 2) * (x - size / 2) + (y - size / 2) * (y - size / 2) <
                    (size / 3) * (size / 3)
                bm.setPixel(x, y, if (inside) a else b)
            }
        }
        return bm
    }

    private fun screenWith(template: Bitmap, at: Int = 10, tint: Int = 0): Bitmap {
        val bm = Bitmap.createBitmap(template.width + 40, template.height + 40, Bitmap.Config.ARGB_8888)
        for (y in 0 until bm.height) {
            for (x in 0 until bm.width) bm.setPixel(x, y, Color.rgb(20, 24, 28))
        }
        for (y in 0 until template.height) {
            for (x in 0 until template.width) {
                val p = template.getPixel(x, y)
                val r = (Color.red(p) + tint).coerceIn(0, 255)
                val g = (Color.green(p) + tint).coerceIn(0, 255)
                val b = (Color.blue(p) + tint).coerceIn(0, 255)
                bm.setPixel(at + x, at + y, Color.rgb(r, g, b))
            }
        }
        return bm
    }

    private fun matchOf(template: Bitmap, at: Int = 10) =
        Match(x = at, y = at, width = template.width, height = template.height, score = 0.99)

    @Test
    fun theSameCropPasses() {
        val template = crop(gold, blue)
        val screen = screenWith(template)
        val score = TemplateMatcher.colourScore(screen, template, matchOf(template))
        assertTrue("the untouched crop scored $score", score >= MatchThreshold.CHROMA)
        assertTrue("the untouched crop scored $score", score > 0.95)
    }

    @Test
    fun theSameShapeInOtherColoursIsRefused() {
        // The two colours swapped: the same shape, the same brightness to the byte, other colours.
        val taught = crop(gold, blue)
        val shown = crop(blue, gold)
        val screen = screenWith(shown)
        val score = TemplateMatcher.colourScore(screen, taught, matchOf(taught))
        assertTrue("the recoloured crop scored $score", score < MatchThreshold.CHROMA)
    }

    @Test
    fun aGlobalTintStillPasses() {
        // The whole screen brighter: a different phone, a different brightness setting, a shadow
        // lifted. A global shift cancels in the mean subtraction, so it cannot be what refuses a step.
        val template = crop(gold, blue)
        val screen = screenWith(template, tint = 30)
        val score = TemplateMatcher.colourScore(screen, template, matchOf(template))
        assertTrue("a tinted screen scored $score", score >= MatchThreshold.CHROMA)
    }

    @Test
    fun aFlatCropHasNoOpinion() {
        // A grey or single-colour control has no chroma contrast: colour says nothing about it, and
        // saying nothing is a pass, exactly as a window with no brightness contrast cannot be a find.
        val flat = crop(Color.rgb(128, 128, 128), Color.rgb(128, 128, 128))
        val screen = screenWith(flat)
        assertEquals(1.0, TemplateMatcher.colourScore(screen, flat, matchOf(flat)), 1e-9)
    }

    @Test
    fun aPlacementTheScreenDoesNotContainIsNotRefused() {
        // A check that cannot be made must never be the reason a step is refused.
        val template = crop(gold, blue)
        val screen = screenWith(template)
        val outside = Match(x = screen.width - 5, y = screen.height - 5, width = 48, height = 48, score = 0.99)
        assertEquals(1.0, TemplateMatcher.colourScore(screen, template, outside), 1e-9)
    }
}
