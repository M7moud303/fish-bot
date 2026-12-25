package com.fishbot

import android.graphics.Bitmap
import com.fishbot.record.TemplateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The matcher as a chain: the exact picture, then the sizes, then the label.
 *
 * The one thing that must not change is the top of the chain. The exact picture at the step's
 * threshold is still the answer when it hits, and the routes behind it only ever answer where it
 * found nothing. These tests are about that boundary and about which route is reported, not about
 * the arithmetic of a score, which TemplateMatcherScoreTest and TemplateMatcherGridTest pin.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class MatcherChainTest {

    private fun argb(v: Int): Int = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    private fun bitmap(pixels: IntArray, width: Int, height: Int): Bitmap =
        Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)

    /** A screen with one picture in it, and the picture cut back out of it. */
    private fun screenWithPicture(): Pair<Bitmap, Bitmap> {
        val width = 540
        val height = 1200
        val atX = 300
        val atY = 600
        val pw = 75
        val ph = 39
        val pixels = IntArray(width * height) { i -> argb(45 + ((i.toLong() * 2654435761L) % 17).toInt()) }
        for (y in 0 until ph) {
            for (x in 0 until pw) {
                pixels[(atY + y) * width + (atX + x)] = argb(50 + ((x * 7 + y * 13 + (x * y) % 11) % 170))
            }
        }
        val screen = bitmap(pixels, width, height)
        return screen to Bitmap.createBitmap(screen, atX, atY, pw, ph)
    }

    /** A screen the picture is not on, and a picture with contrast so it is a real search. */
    private fun screenWithoutPicture(): Pair<Bitmap, Bitmap> {
        val screen = bitmap(IntArray(540 * 1200) { argb(60) }, 540, 1200)
        val pw = 40
        val ph = 40
        val pixels = IntArray(pw * ph) { i -> argb(if ((i % 7) < 3) 220 else 30) }
        return screen to bitmap(pixels, pw, ph)
    }

    @Test
    fun theExactPictureIsStillTheAnswerWhenItHits() {
        val (screen, picture) = screenWithPicture()
        val found = TemplateMatcher.chain(TemplateMatcher.Screen(screen), picture, 0.86)
        assertNotNull("the picture is on the screen at its own size", found)
        assertEquals(TemplateMatcher.Route.EXACT, found!!.route)
        // And it is the same answer the matcher gives on its own, to the field.
        val plain = TemplateMatcher.find(screen, picture, 0.86)
        assertEquals(plain, found.match)
    }

    @Test
    fun aLabelCannotOverrideThePicture() {
        val (screen, picture) = screenWithPicture()
        val found = TemplateMatcher.chain(
            TemplateMatcher.Screen(screen), picture, 0.86,
            label = "Start",
            targets = { listOf(TemplateMatcher.Target("Start", 10, 20, 300, 120)) }
        )
        assertEquals("the picture is the answer when it hits", TemplateMatcher.Route.EXACT, found!!.route)
        assertEquals(300, found.match.x)
    }

    @Test
    fun theTextRouteAnswersWhenThePictureDoesNot() {
        val (screen, picture) = screenWithoutPicture()
        assertNull("precondition: the picture is not on this screen", TemplateMatcher.find(screen, picture, 0.86))
        val found = TemplateMatcher.chain(
            TemplateMatcher.Screen(screen), picture, 0.86,
            label = "Start",
            targets = { listOf(TemplateMatcher.Target("  start ", 100, 200, 80, 40)) }
        )
        assertNotNull("the tree has the label", found)
        assertEquals(TemplateMatcher.Route.TEXT, found!!.route)
        assertEquals(100, found.match.x)
        assertEquals(200, found.match.y)
        assertEquals(80, found.match.width)
        assertEquals(40, found.match.height)
        assertEquals(1.0, found.match.score, 0.0)
    }

    @Test
    fun noLabelAndNoPictureIsStillNothing() {
        val (screen, picture) = screenWithoutPicture()
        assertNull(
            "with no label the chain is the matcher it always was",
            TemplateMatcher.chain(TemplateMatcher.Screen(screen), picture, 0.86)
        )
        assertNull(
            "and a label that is not in the tree answers nothing either",
            TemplateMatcher.chain(
                TemplateMatcher.Screen(screen), picture, 0.86,
                label = "Start",
                targets = { listOf(TemplateMatcher.Target("Cancel", 1, 2, 3, 4)) }
            )
        )
    }
}
