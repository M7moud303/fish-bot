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

        for (row in 0 until ROWS) {
            for (col in 0 until COLS) {
                val x0 = col * cw
                val y0 = row * ch
                if (x0 >= w || y0 >= h) continue
                val x1 = (x0 + cw).coerceAtMost(w)
                val y1 = (y0 + ch).coerceAtMost(h)
                if (differs(before, after, x0, y0, x1, y1, limit)) {
                    changed++
                    if (col < minX) minX = col
                    if (col > maxX) maxX = col
                    if (row < minY) minY = row
                    if (row > maxY) maxY = row
                }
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
}
