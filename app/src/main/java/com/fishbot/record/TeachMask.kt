package com.fishbot.record

import android.graphics.Bitmap

/**
 * What stayed still in the frames before he pressed, as a mask over the step's picture.
 *
 * A crop taught once carries the number that was on the screen that second: a timer, a cost, a
 * count, a x3 multiplier. On a run the number is different, the whole picture scores lower, and the
 * step fails hard even though everything around the number is identical. Excluding the pixels that
 * moved is the difference between "the button is there" and "the button was there with a 4 on it".
 *
 * The mask is built from the frames already in the recorder's ring - the frame he pressed on and the
 * two before it - so teaching costs no extra capture pass, and he paints nothing. A pixel is kept
 * when it is the same in every one of those frames, and ignored when it changed in any of them.
 */
object TeachMask {

    /** Channel-sum difference above which a pixel counts as changed between two frames. */
    const val CHANGED = 24

    /** Below this share of kept pixels the mask says too little, and is not stored at all. */
    const val MIN_KEPT = 0.2f

    /**
     * True where the pixel stayed the same in every frame.
     *
     * The first frame is the one he pressed on and the rest are earlier, so the mask describes the
     * picture the step will be taught with. Fewer than two frames means nothing can be said about
     * what moves, and every pixel is kept.
     */
    fun keep(frames: List<IntArray>, w: Int, h: Int): BooleanArray {
        val out = BooleanArray((w * h).coerceAtLeast(0)) { true }
        if (frames.size < 2 || w <= 0 || h <= 0) return out
        for (f in frames) if (f.size < w * h) return out
        for (i in out.indices) {
            val a = frames[0][i]
            for (k in 1 until frames.size) {
                if (changed(a, frames[k][i])) {
                    out[i] = false
                    break
                }
            }
        }
        return out
    }

    /**
     * True when two rectangles overlap. Touching edges do not count: a cell beside the bubble is not
     * the bubble.
     */
    fun overlaps(
        aLeft: Int, aTop: Int, aRight: Int, aBottom: Int,
        bLeft: Int, bTop: Int, bRight: Int, bBottom: Int
    ): Boolean = aLeft < bRight && bLeft < aRight && aTop < bBottom && bTop < aBottom

    /**
     * Clears every pixel of [keep] inside a rectangle, which is in the picture's own pixels and clamped
     * to it. Returns the same array.
     *
     * A region that belongs to another window is not part of the step's picture, whatever the frames
     * say about it. The bubble is the stillest thing on the screen, so "it did not move" is exactly
     * what makes it useless as evidence: the run moves it out of the press before it looks, and a
     * picture that still holds it can never match.
     */
    fun ignore(
        keep: BooleanArray,
        w: Int,
        h: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ): BooleanArray {
        if (w <= 0 || h <= 0 || keep.size != w * h) return keep
        val l = left.coerceIn(0, w)
        val r = right.coerceIn(0, w)
        val t = top.coerceIn(0, h)
        val b = bottom.coerceIn(0, h)
        for (y in t until b) {
            for (x in l until r) keep[y * w + x] = false
        }
        return keep
    }

    /** The share of the picture the mask keeps, 0..1. */
    fun keptShare(keep: BooleanArray): Float =
        if (keep.isEmpty()) 0f else keep.count { it }.toFloat() / keep.size

    /** White where the pixel is kept, black where it is ignored, which is also how it is drawn. */
    fun pixels(keep: BooleanArray): IntArray =
        IntArray(keep.size) { if (keep[it]) 0xFFFFFFFF.toInt() else 0xFF000000.toInt() }

    /** The mask as a bitmap of the picture's own size, or null when the sizes do not agree. */
    fun bitmap(keep: BooleanArray, w: Int, h: Int): Bitmap? = try {
        if (w <= 0 || h <= 0 || keep.size != w * h) {
            null
        } else {
            Bitmap.createBitmap(pixels(keep), w, h, Bitmap.Config.ARGB_8888)
        }
    } catch (e: Throwable) {
        null
    }

    private fun changed(a: Int, b: Int): Boolean =
        kotlin.math.abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)) +
            kotlin.math.abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)) +
            kotlin.math.abs((a and 0xFF) - (b and 0xFF)) > CHANGED
}
