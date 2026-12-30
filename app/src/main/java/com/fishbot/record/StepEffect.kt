package com.fishbot.record

import android.graphics.Bitmap

/**
 * What a press is declared to do to the screen.
 *
 * A step is a picture and an action; nothing in it says what the press was supposed to achieve. For a
 * button whose only sign of life is the next screen, nothing can say it - the app would be inventing a
 * claim about the game. So a step may declare one:
 *
 *  - [CHANGED]: the region the picture was found in must look different after the press;
 *  - [NONE]: nothing was declared.
 *
 * Every press is watched now, declared or not - a taught row never declares anything, and a row nothing
 * watches is a row whose presses cannot be judged at all. What the declaration decides is the word the
 * ledger writes, so the record keeps saying which kind of press it was looking at:
 *
 *  - [CHANGED_WORD] / [UNCHANGED_WORD]: a declared press, and the promise kept or broken;
 *  - [SAW_CHANGE_WORD] / [SAW_SAME_WORD]: an undeclared press, watched and reported as an observation;
 *  - [NONE_WORD] (`unchecked`): nothing was measured - the box could not be read on the frame.
 *
 * Unchecked is not a pass, and nothing may read it as one.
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

        /** A declared press whose region did not move: the promise this step made, broken. */
        const val UNCHANGED_WORD = "unchanged"

        /** An undeclared press whose region moved. Seen, not promised - so it accuses nobody. */
        const val SAW_CHANGE_WORD = "saw-change"

        /** An undeclared press whose region did not move. Seen, not promised - so it accuses nobody. */
        const val SAW_SAME_WORD = "saw-same"

        /**
         * Nothing was judged: no frame could be read where the control sat, or the press was cut short by
         * the next one before its window ran out. The word for "we did not look", never for a pass.
         */
        const val NONE_WORD = "unchecked"
    }
}

/**
 * The word a watched press is written with.
 *
 * [declared] says whether the step promised anything, [changed] what the region under the finger did. The
 * two are kept apart on purpose: a taught step declares nothing, so its press is an observation, and a
 * press that legitimately changes nothing must not read as a row that has stopped working. Pure, so the
 * four words can be run without a screen or a Context.
 */
fun effectWord(declared: Boolean, changed: Boolean): String = when {
    declared && changed -> StepEffect.CHANGED_WORD
    declared -> StepEffect.UNCHANGED_WORD
    changed -> StepEffect.SAW_CHANGE_WORD
    else -> StepEffect.SAW_SAME_WORD
}

/**
 * The word a settled press is written with, once the phone has had its say about the press itself.
 *
 * A gesture the phone cancelled never happened - his finger during it, the screen locking, another
 * gesture starting - so nothing left and nothing was measured, and the one word that says that is
 * «unchecked»: the reading counts it neither as a press that changed something nor as one that did not.
 * Written as «unchanged» it counts towards the row's «its presses stopped changing anything» flag, which
 * is a sentence about his row for a press the run never made. Cancelled wins over both other facts, and
 * the rule is here rather than in the runner so it can be asserted without a screen or a phone.
 */
fun settledEffectWord(declared: Boolean, changed: Boolean, cancelled: Boolean): String =
    if (cancelled) StepEffect.NONE_WORD else effectWord(declared, changed)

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
         *
         * One reading, with a sampler of its own: the shape a caller that reads once - a test, a page -
         * wants. A caller that reads the same box frame after frame holds an [EffectSampler] instead, so
         * the pixels land in one buffer instead of a new array per frame.
         */
        fun of(screen: Bitmap, x: Int, y: Int, width: Int, height: Int): EffectSample? =
            EffectSampler().of(screen, x, y, width, height)

        /** The grid of a region already read into [pixels], which holds [w] x [h] of them. */
        internal fun ofPixels(pixels: IntArray, w: Int, h: Int): EffectSample {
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
            return EffectSample(cells)
        }
    }
}

/**
 * Reads one region of a frame as an [EffectSample], reusing one pixel buffer between reads.
 *
 * One press is read eleven times: the frame that settles its effect, and every frame of the window before
 * that one. Each read used to allocate the region's whole pixel array - a 150x100 button is 60,000 ints,
 * 240KB, about 2.6MB of garbage per press - to answer with a 12x12 grid, on the capture thread that feeds
 * the bot its pictures.
 *
 * The buffer belongs to the sampler, not to the process: a caller owns its sampler, so two callers can
 * never read into each other's array and nothing needs a lock. It grows by doubling up to [CAP] cells; a
 * box larger than the cap is read into a fresh array each time, so one huge region cannot pin the memory
 * for the rest of the session. The arithmetic is untouched - the mean of every pixel in every cell.
 */
class EffectSampler {

    private companion object {
        /** A megabyte of ints. A control's box is thousands; this is far past any box a press has. */
        const val CAP = 262_144

        /** Where the buffer starts: one small screen region, grown by doubling when a box needs more. */
        const val START = 4_096
    }

    private var buffer = IntArray(0)

    fun of(screen: Bitmap, x: Int, y: Int, width: Int, height: Int): EffectSample? {
        if (screen.isRecycled || width <= 0 || height <= 0) return null
        val left = x.coerceIn(0, screen.width - 1)
        val top = y.coerceIn(0, screen.height - 1)
        val right = (x + width).coerceIn(left + 1, screen.width)
        val bottom = (y + height).coerceIn(top + 1, screen.height)
        val w = right - left
        val h = bottom - top
        if (w < EffectSample.GRID || h < EffectSample.GRID) return null
        val needed = w * h
        val pixels: IntArray = try {
            if (needed > CAP) {
                IntArray(needed)
            } else {
                if (buffer.size < needed) {
                    var size = if (buffer.size == 0) START else buffer.size
                    while (size < needed) size *= 2
                    buffer = IntArray(size.coerceAtMost(CAP))
                }
                buffer
            }
        } catch (e: Throwable) {
            return null
        }
        return try {
            screen.getPixels(pixels, 0, w, left, top, w, h)
            EffectSample.ofPixels(pixels, w, h)
        } catch (e: Throwable) {
            null
        }
    }
}
