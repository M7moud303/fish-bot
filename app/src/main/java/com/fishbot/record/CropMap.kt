package com.fishbot.record

/**
 * A rectangle of the screen, in the coordinates of the crop cut around a press.
 *
 * The crop is cut from a frame whose two axes need not be shrunk by the same amount (the capture's
 * width is rounded down to a multiple of 16 and its height is not), so this is one division per axis
 * and never one for both: with a single factor, a rectangle at the bottom of the screen lands short of
 * where it belongs by a few percent of the height - which is exactly where his bubble sits and where
 * the game's own buttons are.
 */
object CropMap {

    /**
     * [left]..[bottom] are screen pixels, [boxLeft]/[boxTop] are the crop's own origin in the frame,
     * [scaleX]/[scaleY] are screen pixels per frame pixel, and [edge] grows the result by that many
     * crop pixels on every side. A scale of zero or less means "the same as the other axis".
     */
    fun rectInCrop(
        left: Int, top: Int, right: Int, bottom: Int,
        boxLeft: Int, boxTop: Int,
        scaleX: Float, scaleY: Float,
        edge: Int = 0
    ): IntArray {
        val sx = if (scaleX > 0f) scaleX else 1f
        val sy = if (scaleY > 0f) scaleY else sx
        return intArrayOf(
            Math.round(left / sx).toInt() - boxLeft - edge,
            Math.round(top / sy).toInt() - boxTop - edge,
            Math.round(right / sx).toInt() - boxLeft + edge,
            Math.round(bottom / sy).toInt() - boxTop + edge
        )
    }
}
