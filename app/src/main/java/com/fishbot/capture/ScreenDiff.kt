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
     * Where the structure is on a screen: one bit per cell, 1152 of them, 144 bytes as hex.
     *
     * Each cell's nine samples are reduced to a spread - the distance between its brightest and
     * darkest sample - and that spread is compared with the frame's own median spread. A cell above
     * the median holds something the eye would call an edge; a cell below it is flat background. The
     * result is where the structure is, not what colour it is, so a reskin or a tint moves it very
     * little while a control that moved or appeared moves it a lot.
     *
     * It answers the question a failed step cannot answer for itself: is the frame in hand even the
     * screen this step was taught on? A crop offered as a new picture for a step, taken from a screen
     * that is not that step's, is a picture nobody can judge.
     *
     * Computed once at teach time and stored with the step - never per frame. Pure, so it can be
     * tested without a screen.
     */
    fun signature(bitmap: Bitmap): String = signatureOf(sampleFrame(bitmap))

    /** [signature] over an already-sampled frame, for a caller that has one in hand. */
    fun signatureOf(samples: IntArray): String {
        val cells = COLS * ROWS
        if (samples.size < cells * SAMPLES_PER_CELL) return ""
        val spread = IntArray(cells)
        for (cell in 0 until cells) {
            val at = cell * SAMPLES_PER_CELL
            var low = Int.MAX_VALUE
            var high = Int.MIN_VALUE
            for (i in 0 until SAMPLES_PER_CELL) {
                val luma = lumaOf(samples[at + i])
                if (luma < low) low = luma
                if (luma > high) high = luma
            }
            spread[cell] = high - low
        }
        val median = medianOf(spread)
        val bytes = ByteArray((cells + 7) / 8)
        for (cell in 0 until cells) {
            if (spread[cell] > median) {
                bytes[cell / 8] = (bytes[cell / 8].toInt() or (1 shl (cell % 8))).toByte()
            }
        }
        return bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    /**
     * True when two signatures describe the same screen.
     *
     * The share of differing bits, not their count: the same screen photographed twice differs a
     * little almost everywhere and should still match, while a screen that is not this step's differs
     * across a large part of the frame.
     *
     * The quarter is this file's own number, because this file owns the signature and knows what moves
     * it: a tint moves nothing, a control that moved moves a few per cent, and a screen that is not
     * this step's moves about a third. A quarter sits in the gap with room on both sides, and no other
     * track supplies it.
     */
    fun sameScreen(a: String?, b: String?, tolerance: Double = 0.25): Boolean {
        if (a.isNullOrEmpty() || b.isNullOrEmpty()) return false
        if (a == b) return true
        if (a.length != b.length) return false
        val cells = COLS * ROWS
        var different = 0
        for (cell in 0 until cells) {
            val byte = cell / 8
            val mask = 1 shl (cell % 8)
            val x = (a[byte * 2].digitToIntOrNull(16) ?: return false) shl 4 or
                (a[byte * 2 + 1].digitToIntOrNull(16) ?: return false)
            val y = (b[byte * 2].digitToIntOrNull(16) ?: return false) shl 4 or
                (b[byte * 2 + 1].digitToIntOrNull(16) ?: return false)
            if ((x and mask) != (y and mask)) different++
        }
        return different.toDouble() / cells <= tolerance
    }

    /** Perceived brightness of one packed pixel, 0..255. */
    private fun lumaOf(pixel: Int): Int {
        val r = pixel shr 16 and 0xFF
        val g = pixel shr 8 and 0xFF
        val b = pixel and 0xFF
        return (r * 77 + g * 150 + b * 29) shr 8
    }

    /** The middle value of a copy, so the frame's own contrast decides the line, not a constant. */
    private fun medianOf(values: IntArray): Int {
        val sorted = values.copyOf()
        sorted.sort()
        return sorted[sorted.size / 2]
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
    /**
     * Is the screen different enough from the last one scanned that the same search could answer
     * differently?
     *
     * The rescan runs every fifteen seconds over every taught event, and its answer is a pure function of
     * the frame and the pictures: an identical frame gets an identical answer. So the frames are compared
     * first, on the same 24x48 sample the dead-tap check uses, and a screen whose worst cell has not moved
     * beyond the noise floor is not searched at all. A button appearing in the game moves a cell far beyond
     * that floor, so the scan still runs whenever anything actually happened.
     *
     * A null or differently sized [before] is not evidence of a quiet screen: it means there is nothing to
     * compare with, and the scan runs.
     */
    fun scanNeeded(before: IntArray?, now: IntArray, floor: Int): Boolean {
        if (before == null || before.size != now.size || now.isEmpty()) return true
        for (i in now.indices) {
            val p = now[i]
            val q = before[i]
            val d = kotlin.math.abs((p shr 16 and 0xFF) - (q shr 16 and 0xFF)) +
                kotlin.math.abs((p shr 8 and 0xFF) - (q shr 8 and 0xFF)) +
                kotlin.math.abs((p and 0xFF) - (q and 0xFF))
            if (d > floor) return true
        }
        return false
    }

    /**
     * Is the screen different enough from the last one scanned that the same search could answer
     * differently?
     *
     * The rescan runs every fifteen seconds over every taught event, and its answer is a pure function of
     * the frame and the pictures: an identical frame gets an identical answer. So the frames are compared
     * first, on the same 24x48 sample the dead-tap check uses, and a screen whose worst cell has not moved
     * beyond the noise floor is not searched at all. A button appearing in the game moves a cell far beyond
     * that floor, so the scan still runs whenever anything actually happened.
     *
     * A null or differently sized [before] is not evidence of a quiet screen: it means there is nothing to
     * compare with, and the scan runs.
     */
    fun scanNeeded(before: IntArray?, now: IntArray, floor: Int): Boolean {
        if (before == null || before.size != now.size || now.isEmpty()) return true
        for (i in now.indices) {
            val p = now[i]
            val q = before[i]
            val d = kotlin.math.abs((p shr 16 and 0xFF) - (q shr 16 and 0xFF)) +
                kotlin.math.abs((p shr 8 and 0xFF) - (q shr 8 and 0xFF)) +
                kotlin.math.abs((p and 0xFF) - (q and 0xFF))
            if (d > floor) return true
        }
        return false
    }

    /**
     * What the press did, from the change the tap check already measured.
     *
     * [Result.changed] and [changedInBox] are both already computed on every matched frame - this only
     * says what they mean together, in one place, so the runner is not left comparing a note string.
     *
     * A change that covers the screen is not evidence of a wrong press: tapping a row opens a page, and
     * a page opening changes everything. That case is [PressOutcome.LANDED] on purpose, because the next
     * step lives on the other side of the transition and stopping there would end a run on a page that
     * did move.
     */
    fun pressOutcome(result: Result, changedInBox: Boolean): PressOutcome {
        if (result.changed == 0) return PressOutcome.NOTHING
        if (changedInBox) return PressOutcome.LANDED
        val share = result.changed.toFloat() / result.cells.coerceAtLeast(1).toFloat()
        // Below the floor this file already uses for "a change at all", it is noise rather than
        // evidence: the ladder owns that case, not this rule.
        if (share < MIN_CHANGED_FRACTION) return PressOutcome.NOTHING
        if (share > MAX_CHANGED_FRACTION) return PressOutcome.LANDED
        return PressOutcome.ELSEWHERE
    }
}

/** What a press did to the screen, in the three shapes the runner can act on. */
internal enum class PressOutcome {
    /** The change was where the press was: it landed. */
    LANDED,

    /** The screen changed, but not where the press was - something else moved, or something opened. */
    ELSEWHERE,

    /** Nothing changed at all. The ladder owns this one: a slow screen, not a wrong press. */
    NOTHING
}
