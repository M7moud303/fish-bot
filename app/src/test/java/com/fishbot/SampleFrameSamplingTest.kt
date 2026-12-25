package com.fishbot

import android.graphics.Bitmap
import android.graphics.Color
import com.fishbot.capture.ScreenDiff
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The noise floor's frame sample, read a row at a time instead of a pixel at a time.
 *
 * `sampleFrame` used to call `getPixel` once per sample - 10,368 JNI calls per frame, once a second.
 * It reads the sampled rows once each now. The array it returns is compared with the per-pixel
 * version kept verbatim here, position by position, so a sample that moved or a sample that came out
 * in a different slot fails the test rather than shifting the noise floor quietly.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SampleFrameSamplingTest {

    // The grid and the samples per cell, as they were when this reference was taken.
    private val cols = 24
    private val rows = 48
    private val samplesPerCell = 9

    /** The per-pixel version this replaced, kept verbatim as the reference it has to agree with. */
    private fun perPixel(bitmap: Bitmap): IntArray {
        val w = bitmap.width
        val h = bitmap.height
        val cw = (w / cols).coerceAtLeast(1)
        val ch = (h / rows).coerceAtLeast(1)
        val out = IntArray(cols * rows * samplesPerCell)
        var at = 0
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                val x0 = col * cw
                val y0 = row * ch
                val x1 = (x0 + cw).coerceAtMost(w)
                val y1 = (y0 + ch).coerceAtMost(h)
                for (i in 0 until samplesPerCell) {
                    val x = (x0 + (x1 - x0) * ((i % 3) + 1) / 4).coerceIn(0, w - 1)
                    val y = (y0 + (y1 - y0) * ((i / 3) + 1) / 4).coerceIn(0, h - 1)
                    out[at++] = bitmap.getPixel(x, y)
                }
            }
        }
        return out
    }

    /** A frame with structure, so a sample taken from the wrong row cannot agree by luck. */
    private fun frame(w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) {
            for (x in 0 until w) {
                b.setPixel(x, y, Color.rgb((x * 2 + y) % 256, (y * 3) % 256, (x + y * 5) % 256))
            }
        }
        return b
    }

    private fun check(b: Bitmap) {
        assertArrayEquals(perPixel(b), ScreenDiff.sampleFrame(b))
    }

    @Test
    fun aFrameTheGridDividesEvenlySamplesTheSame() {
        check(frame(240, 480))
    }

    @Test
    fun aFrameTheGridDoesNotDivideEvenlySamplesTheSame() {
        check(frame(241, 479))
    }

    @Test
    fun aFrameSmallerThanTheGridSamplesTheSame() {
        check(frame(13, 9))
    }

    @Test
    fun aPhoneSizedFrameSamplesTheSame() {
        check(frame(1080, 2400))
    }
}
