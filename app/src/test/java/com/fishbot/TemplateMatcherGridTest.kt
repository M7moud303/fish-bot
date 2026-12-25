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
 * The screen grid, and the numbers it gives back.
 *
 * A lookup averages the whole capture down to the working grid once and compares every size it tries
 * against that one grid. It used to rebuild the grid inside the loop over sizes, so one picture cost
 * up to seven full passes over the screen and every pass produced the same array. The change is
 * meant to be invisible in the answer, so these tests pin the answer: the score, the place, the size
 * and the scale. The expected numbers were worked out from the arithmetic itself rather than read
 * back out of a run of this code, so they fail if the grid or the walk moves by a pixel.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class TemplateMatcherGridTest {

    /** A low-contrast background, the way a page looks when nothing on it is the thing to press. */
    private fun background(i: Int): Int = 45 + ((i.toLong() * 2654435761L) % 17).toInt()

    /** A two-tone pattern with no repeat inside one picture, so only its own place can score 1.0. */
    private fun pattern(x: Int, y: Int): Int = 50 + ((x * 7 + y * 13 + (x * y) % 11) % 170)

    private fun argb(v: Int): Int = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    private fun bitmap(pixels: IntArray, width: Int, height: Int): Bitmap =
        Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)

    @Test
    fun aPictureThatIsItsOwnScreenScoresOneAtItsOwnPlace() {
        val width = 540
        val height = 1200
        val atX = 300
        val atY = 600
        val pictureW = 75
        val pictureH = 39
        val pixels = IntArray(width * height) { i -> argb(background(i)) }
        for (y in 0 until pictureH) {
            for (x in 0 until pictureW) {
                pixels[(atY + y) * width + (atX + x)] = argb(pattern(x, y))
            }
        }
        val screen = bitmap(pixels, width, height)
        val picture = Bitmap.createBitmap(screen, atX, atY, pictureW, pictureH)

        val match = TemplateMatcher.find(screen, picture, 0.86)
        assertNotNull("the picture is in the screen at its own size", match)
        val found = match!!
        // A 540 wide screen is exactly three pixels to the grid's one, so a picture cut from it
        // averages to the same numbers the grid holds and has to score a clean one.
        assertEquals(1.0, found.score, 1e-9)
        assertEquals(atX, found.x)
        assertEquals(atY, found.y)
        assertEquals(pictureW, found.width)
        assertEquals(pictureH, found.height)
        assertEquals(1f, found.templateScale, 0f)
    }

    @Test
    fun aPictureThatDoesNotLandOnTheGridScoresWhatItAlwaysDid() {
        val width = 640
        val height = 1400
        val atX = 300
        val atY = 800
        val pictureW = 76
        val pictureH = 40
        val pixels = IntArray(width * height) { i -> argb(background(i)) }
        for (y in 0 until pictureH) {
            for (x in 0 until pictureW) {
                val lit = ((x / 38) % 2 == 0) != (y >= 20)
                pixels[(atY + y) * width + (atX + x)] = argb(if (lit) 200 else 50)
            }
        }
        val screen = bitmap(pixels, width, height)
        val picture = Bitmap.createBitmap(screen, atX, atY, pictureW, pictureH)

        val match = TemplateMatcher.find(screen, picture, 0.5)
        assertNotNull("a capture that is not a whole multiple of the grid still finds it", match)
        val found = match!!
        // The one number that matters: the grid is the screen averaged once, and this is what that
        // averaging scores for a picture whose edges fall between grid pixels.
        assertEquals(0.8354162759795709, found.score, 1e-9)
        assertEquals(298, found.x)
        assertEquals(796, found.y)
        assertEquals(74, found.width)
        assertEquals(39, found.height)
        assertEquals(1f, found.templateScale, 0f)
    }

    @Test
    fun aCornerThatChangedStillFindsTheCentreOfThePicture() {
        val width = 540
        val height = 1200
        val atX = 300
        val atY = 600
        val side = 60
        val ring = 12
        val pixels = IntArray(width * height) { i -> argb(background(i)) }
        for (y in 0 until side) {
            for (x in 0 until side) {
                val edge = x < ring || y < ring || x >= side - ring || y >= side - ring
                pixels[(atY + y) * width + (atX + x)] = argb(if (edge) 255 else pattern(x, y))
            }
        }
        val screen = bitmap(pixels, width, height)
        // The picture as it was taught: the whole square, from before its corner changed.
        val taught = IntArray(side * side) { i -> argb(pattern(i % side, i / side)) }
        val picture = bitmap(taught, side, side)

        assertNull(
            "the whole picture cannot match while its edge has changed",
            TemplateMatcher.find(screen, picture, 0.9)
        )
        val match = TemplateMatcher.findTolerant(screen, picture, 0.9)
        assertNotNull("the centre of the picture is still there", match)
        val found = match!!
        // The second look reuses the same grid as the first: it has to land on the centre square
        // exactly, not near it.
        assertEquals(312, found.x)
        assertEquals(612, found.y)
        assertEquals(36, found.width)
        assertEquals(36, found.height)
        assertEquals(1.0, found.score, 1e-9)
    }
}
