package com.fishbot

import android.graphics.Bitmap
import android.graphics.Color
import com.fishbot.ui.CardBlur
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The card's capture summary, read a row at a time instead of a pixel at a time.
 *
 * `describe` used to call `getPixel` once per sampled pixel - 625 JNI reads per capture, on the main
 * thread, inside a layout callback. It now reads each sampled row once and indexes into it. That is
 * only worth doing if the numbers come out identical, so the per-pixel version is kept here as the
 * reference and every size the sampler can meet is compared against it: a grid that divides evenly,
 * one that does not, and one where the step is a single pixel.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class DescribeGridTest {

    /** The sampler this replaced, kept verbatim as the reference it has to agree with. */
    private fun perPixel(tag: String, b: Bitmap?): String {
        if (b == null) return tag + "=null"
        if (b.isRecycled) return tag + "=recycled"
        var sum = 0.0
        var sum2 = 0.0
        var n = 0
        val stepX = (b.width / 24).coerceAtLeast(1)
        val stepY = (b.height / 24).coerceAtLeast(1)
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                val p = b.getPixel(x, y)
                val l = (Color.red(p) * 0.299 + Color.green(p) * 0.587 + Color.blue(p) * 0.114)
                sum += l
                sum2 += l * l
                n++
                x += stepX
            }
            y += stepY
        }
        if (n == 0) return tag + "=empty"
        val mean = sum / n
        val sd = Math.sqrt((sum2 / n - mean * mean).coerceAtLeast(0.0))
        return String.format("%s=%dx%d mean=%.1f std=%.2f", tag, b.width, b.height, mean, sd)
    }

    /** A bitmap with real structure, so a sampler that reads the wrong pixels cannot agree by luck. */
    private fun pattern(w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) {
            for (x in 0 until w) {
                b.setPixel(x, y, Color.rgb((x * 3 + y) % 256, (x + y * 5) % 256, (x * 7 + y * 11) % 256))
            }
        }
        return b
    }

    @Test
    fun aGridThatDividesEvenlySaysWhatThePerPixelReadSaid() {
        val b = pattern(480, 240)
        assertEquals(perPixel("card", b), CardBlur.describe("card", b))
    }

    @Test
    fun aGridThatDoesNotDivideEvenlySaysWhatThePerPixelReadSaid() {
        val b = pattern(61, 47)
        assertEquals(perPixel("card", b), CardBlur.describe("card", b))
    }

    @Test
    fun aBitmapSmallerThanTheGridSaysWhatThePerPixelReadSaid() {
        val b = pattern(13, 9)
        assertEquals(perPixel("card", b), CardBlur.describe("card", b))
    }

    @Test
    fun aSingleRowAndASingleColumnReadTheSame() {
        assertEquals(perPixel("card", pattern(1, 40)), CardBlur.describe("card", pattern(1, 40)))
        assertEquals(perPixel("card", pattern(40, 1)), CardBlur.describe("card", pattern(40, 1)))
    }

    @Test
    fun theTwoEdgeCasesStillSayWhatTheySaid() {
        assertEquals("card=null", CardBlur.describe("card", null))
        val b = pattern(32, 32)
        b.recycle()
        assertEquals("card=recycled", CardBlur.describe("card", b))
    }
}
