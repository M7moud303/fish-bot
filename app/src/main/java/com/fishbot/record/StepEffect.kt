package com.fishbot.record

import android.graphics.Bitmap

/**
 * What a press is declared to do to the screen.
 *
 * A step is a picture and an action; nothing in it says what the press was supposed to achieve. For a
 * button whose only sign of life is the next screen, nothing can say it - the app would be inventing a
 * claim about the game. So a step may declare one, and only a declared step is checked:
 *
 *  - [CHANGED]: the region the picture was found in must look different after the press;
 *  - [NONE]: nothing was declared, and the step is recorded as unchecked.
 *
 * Unchecked is the honest word for a bare button tap. It is not a pass, and nothing may read it as one.
 */
enum class StepEffect(val word: String) {
    NONE("unchecked"),
    CHANGED("changed");

    companion object {
        /**
         * The effect a profile word names, or [NONE] for anything this build does not know.
         *
         * An unknown word is not read as a claim: a declared effect is a promise the app then has to keep
         * with a check, and a word it cannot read cannot be kept. Unchecked says so and blames nothing.
         */
        fun of(raw: String): StepEffect = when (raw.trim().lowercase()) {
            CHANGED_WORD -> CHANGED
            else -> NONE
        }

        const val CHANGED_WORD = "changed"
    }
}

/**
 * A region of one frame, reduced to a small grid of average brightness.
 *
 * The region a control sat in is what a press is judged against: the picture's own box, read the same way
 * before and after, so a tap that opened a page, dismissed a control or replaced it shows up as the grid
 * moving. Brightness alone is the same reading the matcher's first number uses, and it is enough for "did
 * this patch of screen change" - colour would add a second dial for a question this does not ask.
 *
 * Small on purpose: twelve by twelve cells over a control's box is a few hundred comparisons, which is
 * nothing beside the capture it came from, and it is deliberately blind to a single pixel flickering.
 */
class EffectSample private constructor(private val cells: IntArray) {

    /**
     * How far apart two looks at the same region are, as a share of full brightness: 0 is identical and
     * 1 is black against white. NaN when the two grids cannot be compared at all.
     */
    fun difference(other: EffectSample): Double {
        if (other.cells.size != cells.size || cells.isEmpty()) return Double.NaN
        var sum = 0L
        for (i in cells.indices) sum += kotlin.math.abs(cells[i] - other.cells[i])
        return sum.toDouble() / (cells.size * 255.0)
    }

    companion object {
        /** Cells across and down. Twelve keeps a control's box recognisable without reading every pixel. */
        const val GRID = 12

        /**
         * The region's grid, or null when the box is empty, off the frame, or too small to divide.
         *
         * A null is not a verdict: it means the app could not look, and the caller records that as
         * unchecked rather than as unchanged.
         */
        fun of(screen: Bitmap, x: Int, y: Int, width: Int, height: Int): EffectSample? {
            if (screen.isRecycled || width <= 0 || height <= 0) return null
            val left = x.coerceIn(0, screen.width - 1)
            val top = y.coerceIn(0, screen.height - 1)
            val right = (x + width).coerceIn(left + 1, screen.width)
            val bottom = (y + height).coerceIn(top + 1, screen.height)
            val w = right - left
            val h = bottom - top
            if (w < GRID || h < GRID) return null
            val pixels = try {
                IntArray(w * h)
            } catch (e: Throwable) {
                return null
            }
            return try {
                screen.getPixels(pixels, 0, w, left, top, w, h)
                val cells = IntArray(GRID * GRID)
                val counts = IntArray(GRID * GRID)
                for (row in 0 until h) {
                    val cellRow = row * GRID / h
                    val base = row * w
                    for (col in 0 until w) {
                        val cell = cellRow * GRID + col * GRID / w
                        val p = pixels[base + col]
                        val luma = ((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
                        cells[cell] += luma
                        counts[cell]++
                    }
                }
                for (i in cells.indices) if (counts[i] > 0) cells[i] /= counts[i]
                EffectSample(cells)
            } catch (e: Throwable) {
                null
            }
        }
    }
}
