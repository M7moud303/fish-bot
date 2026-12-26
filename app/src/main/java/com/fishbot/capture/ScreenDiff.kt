package com.fishbot.capture

import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.graphics.Bitmap

/**
 * Finds where a screen changed between two frames. This is the tap source that needs no touch
 * signal at all: it only looks at pixels, so a game drawn into a surface is no different from any
 * other screen.
 *
 * It refuses to guess. A change that covers too much of the screen, or too little, or that is
 * spread across the whole frame instead of sitting in one place, is reported as ambiguous rather
 * than turned into a step.
 */
object ScreenDiff {

    data class Result(val x: Int, val y: Int, val changed: Int, val cells: Int, val note: String) {
        val ok: Boolean get() = note.isEmpty()
    }

    private const val COLS = 24
    private const val ROWS = 48
    private const val MIN_CHANGED_FRACTION = 0.002f
    private const val MAX_CHANGED_FRACTION = 0.30f
    private const val MAX_BOX_FRACTION = 0.45f

    /**
     * Did anything on this screen change at all?
     *
     * Not the tap question. [changedCentre] answers "was there a change the size of a tap, in one
     * place" and refuses a full-screen transition as ambiguous - and leaving a stage is exactly a
     * full-screen transition. This answers only the other question, over the whole frame: a low
     * floor, no box, no size ceiling, no heuristics.
     *
     * One predicate cannot answer both. Using the tap one for the stage question called a closed
     * stage open (the run then blamed a row that had behaved) and a tiny results overlay closed.
     */
    fun anyChange(before: Bitmap, after: Bitmap): Boolean {
        if (before.width != after.width || before.height != after.height) return true
        val w = before.width
        val h = after.height
        if (w <= 0 || h <= 0) return false
        val cw = (w / COLS).coerceAtLeast(1)
        val ch = (h / ROWS).coerceAtLeast(1)
        val limit = NoiseFloor.threshold()
        var changed = 0
        for (row in 0 until ROWS) {
            val y = (row * ch + ch / 2).coerceIn(0, h - 1)
            for (col in 0 until COLS) {
                val x = (col * cw + cw / 2).coerceIn(0, w - 1)
                val p = before.getPixel(x, y)
                val q = after.getPixel(x, y)
                val dr = kotlin.math.abs((p shr 16 and 0xFF) - (q shr 16 and 0xFF))
                val dg = kotlin.math.abs((p shr 8 and 0xFF) - (q shr 8 and 0xFF))
                val db = kotlin.math.abs((p and 0xFF) - (q and 0xFF))
                if (dr + dg + db > limit) {
                    changed++
                    // Two cells, not one: a blinking cursor or a single changed glyph is not the
                    // game leaving the stage, and a transition covers the frame.
                    if (changed >= 2) return true
                }
            }
        }
        return false
    }

    fun changedCentre(before: Bitmap, after: Bitmap): Result {
        if (before.width != after.width || before.height != after.height) {
            return Result(0, 0, 0, 0, "الأبعاد مختلفة")
        }
        val w = before.width
        val h = after.height
        if (w <= 0 || h <= 0) return Result(0, 0, 0, 0, "صورة فاضية")

        val cw = (w / COLS).coerceAtLeast(1)
        val ch = (h / ROWS).coerceAtLeast(1)
        val cells = COLS * ROWS
        // Never lower than the fixed floor, never lower than what this screen does on its own.
        val limit = NoiseFloor.threshold()
        var changed = 0
        var minX = COLS
        var minY = ROWS
        var maxX = -1
        var maxY = -1

        // Every sample used to be a getPixel - one JNI call per pixel, 20,736 of them for a quiet
        // frame, on the path every tap pays. Each sampled row is read once now and the samples are
        // taken out of it. The same pixels are compared with the same threshold, so the answer
        // cannot move; a quiet frame costs 144 row reads instead of 20,736 pixel reads.
        val band = Band(w)
        val cellChanged = BooleanArray(COLS)
        for (row in 0 until ROWS) {
            val y0 = row * ch
            if (y0 >= h) continue
            val y1 = (y0 + ch).coerceAtMost(h)
            val stepY = ((y1 - y0) / 3).coerceAtLeast(1)
            cellChanged.fill(false)
            // The rows are walked outside the columns, so each sampled row is read once for the
            // whole band instead of once per cell.
            var y = y0
            while (y < y1) {
                val ra = band.rowA(before, y)
                val rb = band.rowB(after, y)
                for (col in 0 until COLS) {
                    if (cellChanged[col]) continue
                    val x0 = col * cw
                    if (x0 >= w) continue
                    val x1 = (x0 + cw).coerceAtMost(w)
                    val stepX = ((x1 - x0) / 3).coerceAtLeast(1)
                    var x = x0
                    while (x < x1) {
                        val p = ra[x]
                        val q = rb[x]
                        val dr = kotlin.math.abs((p shr 16 and 0xFF) - (q shr 16 and 0xFF))
                        val dg = kotlin.math.abs((p shr 8 and 0xFF) - (q shr 8 and 0xFF))
                        val db = kotlin.math.abs((p and 0xFF) - (q and 0xFF))
                        if (dr + dg + db > limit) {
                            cellChanged[col] = true
                            break
                        }
                        x += stepX
                    }
                }
                y += stepY
            }
            for (col in 0 until COLS) {
                if (!cellChanged[col]) continue
                changed++
                if (col < minX) minX = col
                if (col > maxX) maxX = col
                if (row < minY) minY = row
                if (row > maxY) maxY = row
            }
        }

        val fraction = changed.toFloat() / cells.toFloat()
        if (changed == 0) return Result(0, 0, 0, cells, "الشاشة ما اتغيرتش")
        if (fraction < MIN_CHANGED_FRACTION) {
            return Result(0, 0, changed, cells, "التغيير أصغر من إنه يكون دوسة")
        }
        if (fraction > MAX_CHANGED_FRACTION) {
            return Result(0, 0, changed, cells, "الشاشة اتغيرت كلها — مش دوسة")
        }
        val boxFraction = ((maxX - minX + 1) * (maxY - minY + 1)).toFloat() / cells.toFloat()
        if (boxFraction > MAX_BOX_FRACTION) {
            return Result(0, 0, changed, cells, "التغيير منتشر على الشاشة")
        }

        val cx = (((minX + maxX + 1) / 2f) / COLS * w).toInt().coerceIn(0, w - 1)
        val cy = (((minY + maxY + 1) / 2f) / ROWS * h).toInt().coerceIn(0, h - 1)
        return Result(cx, cy, changed, cells, "")
    }

    /**
     * One row of each bitmap, held while a walk stays on it.
     *
     * A sample used to be a `getPixel` call, which is a JNI call. A row is read once instead and the
     * samples come out of it: the same values from the same place, without the call per pixel.
     */
    private class Band(width: Int) {
        private val a = IntArray(width)
        private val b = IntArray(width)
        private var ya = -1
        private var yb = -1

        fun rowA(bitmap: Bitmap, y: Int): IntArray {
            if (ya != y) {
                bitmap.getPixels(a, 0, bitmap.width, 0, y, bitmap.width, 1)
                ya = y
            }
            return a
        }

        fun rowB(bitmap: Bitmap, y: Int): IntArray {
            if (yb != y) {
                bitmap.getPixels(b, 0, bitmap.width, 0, y, bitmap.width, 1)
                yb = y
            }
            return b
        }
    }

    private fun differs(a: Bitmap, b: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int, limit: Int): Boolean {
        val stepX = ((x1 - x0) / 3).coerceAtLeast(1)
        val stepY = ((y1 - y0) / 3).coerceAtLeast(1)
        var x = x0
        while (x < x1) {
            var y = y0
            while (y < y1) {
                val p = a.getPixel(x, y)
                val q = b.getPixel(x, y)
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

    /**
     * One frame reduced to the pixels the comparison actually looks at.
     *
     * Kept so an idle frame can be remembered cheaply and compared with the next one: the whole
     * point of the measured noise floor is that it is measured on this phone's own screen, and
     * holding a bitmap for it would be holding a megabyte to answer a question about 24 by 48
     * cells.
     */
    fun sampleFrame(bitmap: Bitmap): IntArray {
        val w = bitmap.width
        val h = bitmap.height
        val cw = (w / COLS).coerceAtLeast(1)
        val ch = (h / ROWS).coerceAtLeast(1)
        val out = IntArray(COLS * ROWS * SAMPLES_PER_CELL)
        // Each sample used to be a getPixel - 24x48 cells x 9 samples = 10,368 JNI calls, once a
        // second, to measure what this screen does on its own. The three sampled rows of a band are
        // read once each now and the samples are taken out of them: 144 row reads for the frame.
        // The samples are the same pixels in the same order, so the array cannot move.
        val rowPixels = IntArray(w)
        for (row in 0 until ROWS) {
            val y0 = row * ch
            val y1 = (y0 + ch).coerceAtMost(h)
            for (yi in 0 until 3) {
                val y = (y0 + (y1 - y0) * (yi + 1) / 4).coerceIn(0, h - 1)
                bitmap.getPixels(rowPixels, 0, w, 0, y, w, 1)
                for (col in 0 until COLS) {
                    val x0 = col * cw
                    val x1 = (x0 + cw).coerceAtMost(w)
                    for (xi in 0 until 3) {
                        val x = (x0 + (x1 - x0) * (xi + 1) / 4).coerceIn(0, w - 1)
                        out[(row * COLS + col) * SAMPLES_PER_CELL + yi * 3 + xi] = rowPixels[x]
                    }
                }
            }
        }
        return out
    }

    /**
     * The largest change between two sampled frames in one cell, in the same units the comparison
     * uses: the sum of the three channel differences, out of 765. Pure, so the measurement can be
     * tested without a screen.
     */
    fun maxCellDiff(before: IntArray, after: IntArray): Int {
        if (before.size != after.size || before.isEmpty()) return -1
        var worst = 0
        var at = 0
        while (at + SAMPLES_PER_CELL <= before.size) {
            var cell = 0
            for (i in 0 until SAMPLES_PER_CELL) {
                val p = before[at + i]
                val q = after[at + i]
                val dr = kotlin.math.abs((p shr 16 and 0xFF) - (q shr 16 and 0xFF))
                val dg = kotlin.math.abs((p shr 8 and 0xFF) - (q shr 8 and 0xFF))
                val db = kotlin.math.abs((p and 0xFF) - (q and 0xFF))
                if (dr + dg + db > cell) cell = dr + dg + db
            }
            if (cell > worst) worst = cell
            at += SAMPLES_PER_CELL
        }
        return worst
    }

    /** Three by three pixels inside every cell, the same grid the comparison walks. */
    private const val SAMPLES_PER_CELL = 9

    /**
     * Did anything change inside one rectangle, in the frame's own pixels?
     *
     * The tap judgement asks "did the screen change at all", which is the right question for a run
     * that must not repeat a dead tap. It is not the right question for a step that taps something
     * with a visible result - a marked element, a selected row - because a change somewhere else is
     * not that result. This answers the narrower question, and it is deliberately a separate
     * question rather than a change to [changedCentre]: what a run does about it is a decision, and
     * the reading is not.
     */
    fun changedIn(before: Bitmap, after: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Boolean {
        if (before.width != after.width || before.height != after.height) return false
        val w = before.width
        val h = before.height
        if (w <= 0 || h <= 0) return false
        val cw = (w / COLS).coerceAtLeast(1)
        val ch = (h / ROWS).coerceAtLeast(1)
        val limit = NoiseFloor.threshold()
        for (row in 0 until ROWS) {
            for (col in 0 until COLS) {
                val cx = col * cw
                val cy = row * ch
                if (cx + cw < x0 || cx > x1 || cy + ch < y0 || cy > y1) continue
                val ex = (cx + cw).coerceAtMost(w)
                val ey = (cy + ch).coerceAtMost(h)
                if (differs(before, after, cx, cy, ex, ey, limit)) return true
            }
        }
        return false
    }
}
