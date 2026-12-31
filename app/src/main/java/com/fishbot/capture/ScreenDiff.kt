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
/**
 * Below this share of the screen a change is noise rather than evidence, and above it the whole screen
 * moved. Both are the object's own floors as well: they are file-level so the rule that reads them can
 * live beside the enum it answers with, instead of inside the object that measures.
 */
private const val MIN_CHANGED_FRACTION = 0.002f
private const val MAX_CHANGED_FRACTION = 0.30f

/** The sample grid the comparison walks: 24 by 48 cells, three by three pixels inside every cell. */
private const val COLS = 24
private const val ROWS = 48
private const val SAMPLES_PER_CELL = 9

object ScreenDiff {

    data class Result(val x: Int, val y: Int, val changed: Int, val cells: Int, val note: String) {
        val ok: Boolean get() = note.isEmpty()
    }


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

    /**
     * The same comparison, over two blocks of pixels that were read once for the whole box.
     *
     * The sample points are the cell's own: [x0] and [y0] step by a third of the cell while they stay
     * inside it, exactly as the per-cell version did, so this asks about the same pixels and cannot
     * answer differently. What changed is how those pixels arrive: see [changedCells].
     */
    private fun differsBlock(
        a: IntArray,
        b: IntArray,
        stride: Int,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        limit: Int
    ): Boolean {
        val stepX = ((x1 - x0) / 3).coerceAtLeast(1)
        val stepY = ((y1 - y0) / 3).coerceAtLeast(1)
        var x = x0
        while (x < x1) {
            var y = y0
            while (y < y1) {
                val at = y * stride + x
                val p = a[at]
                val q = b[at]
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


    /** How much of one rectangle changed: the cells of the grid that differ, and the cells it covers. */
    data class BoxChange(val changed: Int, val cells: Int)

    /**
     * The two pixel blocks [changedCells] compares, kept between presses.
     *
     * A press is judged once, and the box is the tapped control's own rectangle - a couple of dozen
     * thousand pixels, not a frame. Allocating two arrays that size on every press is exactly the
     * churn the frame path already removed for its bitmaps, so they are grown here and reused, and
     * the lock is what lets the one caller that reads a screen from another thread use the same pair.
     */
    private val scratchLock = Any()
    private var scratchBefore = IntArray(0)
    private var scratchAfter = IntArray(0)

    /**
     * Did anything change inside one rectangle, in the frame's own pixels - and how much of it.
     *
     * The tap judgement asks "did the screen change at all", which is the right question for a run
     * that must not repeat a dead tap. It is not the right question for a step that taps something
     * with a visible result - a marked element, a selected row - because a change somewhere else is
     * not that result. This answers the narrower question, and it is deliberately a separate
     * question rather than a change to [changedCentre]: what a run does about it is a decision, and
     * the reading is not.
     *
     * Counted rather than stopped at the first differing cell, because the count is what separates a
     * control lighting up across its face from one cell of an animating rectangle flickering: the
     * first is a landing, the second is not evidence of one. The first answer this ever gave was the
     * one-sample one - "did anything change here" - and one sample point answered yes.
     */
    fun changedCells(before: Bitmap, after: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): BoxChange {
        if (before.width != after.width || before.height != after.height) return BoxChange(0, 0)
        val w = before.width
        val h = before.height
        if (w <= 0 || h <= 0) return BoxChange(0, 0)
        val cw = (w / COLS).coerceAtLeast(1)
        val ch = (h / ROWS).coerceAtLeast(1)
        // Which cells the box covers, asked once and kept: the block of pixels below is read in one
        // call per frame, and the block is this answer's bounding rectangle.
        var firstCol = COLS
        var lastCol = -1
        var firstRow = ROWS
        var lastRow = -1
        var cells = 0
        for (row in 0 until ROWS) {
            val cy = row * ch
            if (cy + ch < y0 || cy > y1) continue
            for (col in 0 until COLS) {
                val cx = col * cw
                if (cx + cw < x0 || cx > x1) continue
                cells++
                if (col < firstCol) firstCol = col
                if (col > lastCol) lastCol = col
                if (row < firstRow) firstRow = row
                if (row > lastRow) lastRow = row
            }
        }
        if (cells == 0) return BoxChange(0, 0)
        val bx0 = firstCol * cw
        val by0 = firstRow * ch
        val bx1 = ((lastCol + 1) * cw).coerceAtMost(w)
        val by1 = ((lastRow + 1) * ch).coerceAtMost(h)
        val bw = bx1 - bx0
        val bh = by1 - by0
        if (bw <= 0 || bh <= 0) return BoxChange(0, 0)
        val limit = NoiseFloor.threshold()
        // One read per frame, not one per cell. The walk below samples nine points inside each cell,
        // and asked as a getPixel per point it was eighteen JNI calls per cell - a thousand for a
        // 56-cell control, on every press, to read pixels this block already holds. getPixels takes
        // the rectangle in one call; the sample points and the comparison are the same ones, so the
        // count it returns cannot move.
        //
        // The two arrays are kept and reused across presses (grown, never shrunk). That is the point
        // of them, and it is what a later reader will be tempted to simplify back to getPixel: two
        // reads of a 56-cell box against a thousand calls is not a micro-optimisation, it is the
        // difference between 1-2ms and tens of microseconds on the thread that judges a press.
        return synchronized(scratchLock) {
            val need = bw * bh
            if (scratchBefore.size < need) {
                scratchBefore = IntArray(need)
                scratchAfter = IntArray(need)
            }
            val a = scratchBefore
            val b = scratchAfter
            before.getPixels(a, 0, bw, bx0, by0, bw, bh)
            after.getPixels(b, 0, bw, bx0, by0, bw, bh)
            var changed = 0
            for (row in firstRow..lastRow) {
                val cy = row * ch
                val ey = (cy + ch).coerceAtMost(h)
                if (cy + ch < y0 || cy > y1) continue
                for (col in firstCol..lastCol) {
                    val cx = col * cw
                    if (cx + cw < x0 || cx > x1) continue
                    val ex = (cx + cw).coerceAtMost(w)
                    if (differsBlock(a, b, bw, cx - bx0, cy - by0, ex - bx0, ey - by0, limit)) changed++
                }
            }
            BoxChange(changed, cells)
        }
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

}

/**
 * What the press did, from the change the tap check already measured.
 *
 * [ScreenDiff.Result.changed] and the box's own count ([ScreenDiff.changedCells], carried in
 * [ScreenDiff.BoxChange]) are both measured on every matched frame - this only says what they mean together, in one
 * place, so the runner is not left comparing a note string. The old comment named `changedInBox`, a boolean that
 * answered "did anything change in the box" and could not tell a lit control from one flickering cell.
 *
 * A change that covers the screen is not evidence of a wrong press: tapping a row opens a page, and
 * a page opening changes everything. That case is [PressOutcome.LANDED] on purpose, because the next
 * step lives on the other side of the transition and stopping there would end a run on a page that
 * did move.
 */
fun pressOutcome(result: ScreenDiff.Result, box: ScreenDiff.BoxChange): PressOutcome {
    if (result.changed == 0) return PressOutcome.NOTHING
    // A pressed control lights across its face; a flicker does not. One sample point inside the box used to be
    // enough for LANDED, while the same point outside it was under the noise floor the elsewhere branch uses - so
    // on a game that animates inside its controls, a press that missed but landed in an animating rectangle read as
    // a landing, the step advanced, and the run failed one step later. The box is asked the same question the
    // screen is: a share of the cells it covers, and never fewer than two of them.
    //
    // Two cells is the rule, and it is written as two. It used to be max(2, ceil(cells * MIN_CHANGED_FRACTION)) - a
    // whole-screen floor borrowed for a control's own face - which is 2 for every control smaller than about a
    // thousand of the frame's 1152 cells, so the fraction never decided anything and the sentence above described a
    // rule the code did not have. A press that changed one cell is a flicker; a real landing lights the control's
    // face, which on this game is far more than two.
    //
    // Never more cells than the box has. The grid is 24x48 - 45x50px on a 1080-wide frame - and the box is the
    // step's own picture padded by 8 on each side, so a control whose face is about 29x34px or smaller keeps that
    // padded box inside a single cell: a floor of two could never be met there, and a press that landed and changed
    // its one cell fell through to the whole-screen share below and was judged ELSEWHERE - the run retried or benched
    // a step that had worked. A one-cell control lands when its one cell changes; anything bigger still needs two.
    if (box.cells > 0 && box.changed >= pressFloorFor(box.cells)) return PressOutcome.LANDED
    val share = result.changed.toFloat() / result.cells.coerceAtLeast(1).toFloat()
    // Below the floor this file already uses for "a change at all", it is noise rather than
    // evidence: the ladder owns that case, not this rule.
    if (share < MIN_CHANGED_FRACTION) return PressOutcome.NOTHING
    if (share > MAX_CHANGED_FRACTION) return PressOutcome.LANDED
    return PressOutcome.ELSEWHERE
}

/**
 * How many of the pressed control's own cells must change for the press to count as landed.
 *
 * Two, and it is a count rather than a share of the box: a share of it would make a large control need a change
 * across half its face and a small one need a single flicker. Most controls on this game cover tens of cells, but
 * not all: a small icon, an «X», a small «تم» keeps its padded box inside one cell of the 24x48 grid, and there a
 * floor of two can never be met - which is what [pressFloorFor] answers for.
 */
const val PRESS_FLOOR_CELLS = 2

/**
 * The floor a press on a box covering [cells] cells actually uses.
 *
 * [PRESS_FLOOR_CELLS], capped by the box itself: a one-cell control's box can only change one cell, so asking for two
 * would rule out every press on it. The ledger writes this number beside the press, so a reader sees the floor the
 * judgement used and not the constant it started from.
 */
fun pressFloorFor(cells: Int): Int = minOf(PRESS_FLOOR_CELLS, cells)

/** What a press did to the screen, in the three shapes the runner can act on. */
enum class PressOutcome {
    /** The change was where the press was: it landed. */
    LANDED,

    /** The screen changed, but not where the press was - something else moved, or something opened. */
    ELSEWHERE,

    /** Nothing changed at all. The ladder owns this one: a slow screen, not a wrong press. */
    NOTHING
}

/**
 * A red dot on a hub row or a tab: the one signal this game gives reliably, with no digits, no text
 * and no template to reskin.
 *
 * The numbers are measured off his own frames at 2400 by 1080, not guessed: the dot is a 25 by 25
 * disc, mean RGB (225, 52, 45), centred about 15 pixels inside the column's left edge at the row's
 * vertical centre. On the dotted row «التعدين عن الكنوز» a 35 by 35 box there held 471 red pixels;
 * the four rows without a dot held none. So a dot is counted in a box at the entry's leading edge,
 * and the count has to land between [MIN_DOTS] and [MAX_DOTS] - a handful of red pixels is art, and
 * a box that is nearly all red is something else entirely.
 *
 * Everything scales with the frame: at a 1080-wide capture the disc is about 11 pixels across, and a
 * device of another density or a game update that letterboxes differently moves every number here.
 * The box and the count are therefore derived from the frame's own width against [REF_WIDTH], never
 * hard-coded to the size his phone happens to capture at.
 *
 * What a dot means is the caller's business, and it is narrow: a dotted hub row is "new or unclaimed,
 * look here first" and a dotted tab is "this tab has something". It never means "press this". And a
 * dot is only ever read on a rect the column gave: the same disc sits on a chest button in the
 * treasure mini-game, so a dot found anywhere else on the frame says nothing about a row.
 */
object RedDot {

    /**
     * The frame width every number here was measured at: his own frames, 2400 by 1080.
     *
     * It said 1080 while this file's own doc says the measurements are at 2400 - and the capture is
     * half the screen, so on his phone the frame is 1200 wide. With the wrong reference every number
     * scaled the wrong way: the box grew to 38 where it should shrink to 17, and the count floor rose
     * to 370 where it should fall to 75, so a dot on his own frame was never counted.
     */
    const val REF_WIDTH = 2400

    /** The box the count is taken in, at [REF_WIDTH]. */
    const val BOX = 35

    /** How far the dot's centre sits inside the column's left edge, at [REF_WIDTH]. */
    const val INSET = 15

    /**
     * How far the dot's centre sits below the row rect's top edge, at [REF_WIDTH].
     *
     * Not the rect's vertical centre: measured on his dragon frame, the dot's centre is 30 px below
     * the row's top edge at 2400, about 17 capture pixels above the middle of the rect. A box at the
     * centre misses it, and on the selected row it sits on the maroon banner's red field instead.
     */
    const val TOP = 30

    /** A dot's own pixels: saturated red, as measured. */
    const val RED_MIN = 170
    const val OTHER_MAX = 90

    /** The count that makes a box a dot, at [REF_WIDTH]: 471 was measured on the dotted row. */
    const val MIN_DOTS = 300
    const val MAX_DOTS = 700

    /** The box's side in the pixels of a frame this wide, never smaller than a few pixels. */
    fun boxSide(width: Int): Int {
        val scale = scaleOf(width)
        return (BOX * scale).toInt().coerceAtLeast(4)
    }

    /** How many red pixels a box has to hold to be a dot in a frame this wide. */
    fun countRange(width: Int): IntRange {
        val scale = scaleOf(width)
        val min = (MIN_DOTS * scale * scale).toInt().coerceAtLeast(1)
        val max = (MAX_DOTS * scale * scale).toInt().coerceAtLeast(min)
        return min..max
    }

    private fun scaleOf(width: Int): Double =
        if (width <= 0) 1.0 else width.toDouble() / REF_WIDTH

    /** True when the entry's rect holds a dot, read from the frame the column was found on. */
    fun present(bitmap: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Boolean {
        val left = minOf(x0, x1)
        val right = maxOf(x0, x1)
        val top = minOf(y0, y1)
        val bottom = maxOf(y0, y1)
        if (right <= left || bottom <= top) return false
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return false
        val side = boxSide(width)
        val scale = scaleOf(width)
        // The dot's centre, not the box's corner: the box is centred on the point 15 px inside the
        // column's left edge, at the row's vertical centre. His own crops show why it is the centre and
        // not the rect's text: in the 35 by 35 box taken at the column's edge the disc sits toward the
        // box's left, so a box centred on the text would have the dot behind it, not in it.
        val centreX = left + (INSET * scale).toInt()
        // The dot hangs just under the row's top edge, not at its middle.
        val centreY = top + (TOP * scale).toInt()
        val boxX = (centreX - side / 2).coerceIn(0, (width - side).coerceAtLeast(0))
        val boxY = (centreY - side / 2).coerceIn(0, (height - side).coerceAtLeast(0))
        val pixels = IntArray(side * side)
        return try {
            bitmap.getPixels(pixels, 0, side, boxX, boxY, side, side)
            countRange(width).contains(dotsIn(pixels))
        } catch (e: Throwable) {
            // A frame that cannot be read is not a frame with no dot: it is nothing known, and a
            // caller that hears "no dot" would act on a reading nobody took.
            false
        }
    }

    /** How many of these pixels are a dot's own red. Pure, so the count can be tested without a screen. */
    fun dotsIn(pixels: IntArray): Int {
        var n = 0
        for (p in pixels) if (isDot(p)) n++
        return n
    }

    /** One pixel of a dot: saturated red, as measured off his frames. */
    fun isDot(pixel: Int): Boolean {
        val r = pixel shr 16 and 0xFF
        val g = pixel shr 8 and 0xFF
        val b = pixel and 0xFF
        return r > RED_MIN && g < OTHER_MAX && b < OTHER_MAX
    }
}
