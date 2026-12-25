package com.fishbot

import android.graphics.Bitmap
import android.graphics.Color
import com.fishbot.capture.NoiseFloor
import com.fishbot.capture.ScreenDiff
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The tap source's change reading, sampled a row at a time instead of a pixel at a time.
 *
 * `changedCentre` used to call `getPixel` once per sample - 20,736 JNI calls for a quiet frame, and
 * a quiet frame is the common one. It reads each sampled row once now. That is only worth having if
 * the reading is the same reading, so the per-pixel version is kept here verbatim and every answer
 * the comparison can give is checked against it: nothing changed, a tap-sized change, a change too
 * small to be a tap, one that covers the screen, one that is spread across it, and two frames of
 * different sizes.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ChangedCentreSamplingTest {

    // The grid the comparison uses, as it was when this reference was taken.
    private val cols = 24
    private val rows = 48
    private val minChangedFraction = 0.002f
    private val maxChangedFraction = 0.30f
    private val maxBoxFraction = 0.45f

    /** The per-pixel version this replaced, kept verbatim as the reference it has to agree with. */
    private fun perPixel(before: Bitmap, after: Bitmap): ScreenDiff.Result {
        if (before.width != after.width || before.height != after.height) {
            return ScreenDiff.Result(0, 0, 0, 0, "الأبعاد مختلفة")
        }
        val w = before.width
        val h = after.height
        if (w <= 0 || h <= 0) return ScreenDiff.Result(0, 0, 0, 0, "صورة فاضية")

        val cw = (w / cols).coerceAtLeast(1)
        val ch = (h / rows).coerceAtLeast(1)
        val cells = cols * rows
        val limit = NoiseFloor.threshold()
        var changed = 0
        var minX = cols
        var minY = rows
        var maxX = -1
        var maxY = -1

        fun differs(x0: Int, y0: Int, x1: Int, y1: Int): Boolean {
            val stepX = ((x1 - x0) / 3).coerceAtLeast(1)
            val stepY = ((y1 - y0) / 3).coerceAtLeast(1)
            var x = x0
            while (x < x1) {
                var y = y0
                while (y < y1) {
                    val p = before.getPixel(x, y)
                    val q = after.getPixel(x, y)
                    val dr = kotlin.math.abs((p shr 16 and 0xFF) - (q shr 16 and 0xFF))
                    val dg = kotlin.math.abs((p shr 8 and 0xFF) - (q shr 8 and 0xFF))
                    val db = kotlin.math.abs((p and 0xFF) - (q and 0xFF))
                    if (dr + dg + db > limit) return true
                    y += stepY
                }
                x += stepX
            }
            return false
        }

        for (row in 0 until rows) {
            for (col in 0 until cols) {
                val x0 = col * cw
                val y0 = row * ch
                if (x0 >= w || y0 >= h) continue
                val x1 = (x0 + cw).coerceAtMost(w)
                val y1 = (y0 + ch).coerceAtMost(h)
                if (differs(x0, y0, x1, y1)) {
                    changed++
                    if (col < minX) minX = col
                    if (col > maxX) maxX = col
                    if (row < minY) minY = row
                    if (row > maxY) maxY = row
                }
            }
        }

        val fraction = changed.toFloat() / cells.toFloat()
        if (changed == 0) return ScreenDiff.Result(0, 0, 0, cells, "الشاشة ما اتغيرتش")
        if (fraction < minChangedFraction) {
            return ScreenDiff.Result(0, 0, changed, cells, "التغيير أصغر من إنه يكون دوسة")
        }
        if (fraction > maxChangedFraction) {
            return ScreenDiff.Result(0, 0, changed, cells, "الشاشة اتغيرت كلها — مش دوسة")
        }
        val boxFraction = ((maxX - minX + 1) * (maxY - minY + 1)).toFloat() / cells.toFloat()
        if (boxFraction > maxBoxFraction) {
            return ScreenDiff.Result(0, 0, changed, cells, "التغيير منتشر على الشاشة")
        }
        val cx = (((minX + maxX + 1) / 2f) / cols * w).toInt().coerceIn(0, w - 1)
        val cy = (((minY + maxY + 1) / 2f) / rows * h).toInt().coerceIn(0, h - 1)
        return ScreenDiff.Result(cx, cy, changed, cells, "")
    }

    /** A frame with structure, so a sampler that reads the wrong place cannot agree by luck. */
    private fun frame(w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) {
            for (x in 0 until w) {
                b.setPixel(x, y, Color.rgb((x * 2 + y) % 256, (y * 3) % 256, (x + y * 5) % 256))
            }
        }
        return b
    }

    private fun paint(b: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int, colour: Int) {
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                if (x in 0 until b.width && y in 0 until b.height) b.setPixel(x, y, colour)
            }
        }
    }

    private fun check(before: Bitmap, after: Bitmap) {
        assertEquals(perPixel(before, after), ScreenDiff.changedCentre(before, after))
    }

    @Test
    fun aFrameThatDidNotChangeReadsTheSame() {
        val a = frame(240, 480)
        check(a, frame(240, 480))
    }

    @Test
    fun aTapSizedChangeReadsTheSame() {
        val before = frame(240, 480)
        val after = frame(240, 480)
        paint(after, 100, 200, 140, 240, Color.WHITE)
        check(before, after)
    }

    @Test
    fun aChangeTooSmallToBeATapReadsTheSame() {
        val before = frame(240, 480)
        val after = frame(240, 480)
        paint(after, 100, 200, 102, 202, Color.WHITE)
        check(before, after)
    }

    @Test
    fun aChangeThatCoversTheScreenReadsTheSame() {
        val before = frame(240, 480)
        val after = frame(240, 480)
        paint(after, 0, 0, 240, 480, Color.BLACK)
        check(before, after)
    }

    @Test
    fun aChangeSpreadAcrossTheScreenReadsTheSame() {
        val before = frame(240, 480)
        val after = frame(240, 480)
        var y = 0
        while (y < 480) {
            var x = 0
            while (x < 240) {
                paint(after, x, y, x + 6, y + 6, Color.WHITE)
                x += 30
            }
            y += 30
        }
        check(before, after)
    }

    @Test
    fun framesOfDifferentSizesReadTheSame() {
        check(frame(240, 480), frame(241, 480))
    }

    @Test
    fun aSizeThatDoesNotDivideTheGridReadsTheSame() {
        val before = frame(241, 479)
        val after = frame(241, 479)
        paint(after, 50, 60, 90, 100, Color.WHITE)
        check(before, after)
    }

    @Test
    fun aFrameSmallerThanTheGridReadsTheSame() {
        val before = frame(13, 9)
        val after = frame(13, 9)
        paint(after, 2, 2, 6, 6, Color.WHITE)
        check(before, after)
    }
}
