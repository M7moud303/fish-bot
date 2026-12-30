package com.fishbot.capture

import android.graphics.Bitmap

/**
 * A screen's fingerprint: the 64-bit dHash of a frame.
 *
 * Named FramePrint and not ScreenFingerprint, because record/ScreenFingerprint already exists and does something
 * else - it normalises the words on a screen into an event key. Two objects with one name under two star imports
 * made the name unresolved everywhere it was used, which is what broke the build on the first version of this file.
 *
 * The frame is reduced to 9 x 8 greyscale and each pixel is compared with the one to its right - brighter is a 1,
 * darker or equal is a 0 - which gives 8 rows of 8 bits. That is a number that survives a repaint, a scroll of a few
 * pixels and a brightness change, and changes when the screen is a different screen.
 *
 * It is a measurement, not a decision. Nothing in the run path reads it yet: it earns a place there only after it is
 * measured on his own frames, and the numbers that would earn it are how close two frames of the same screen are and
 * how far apart two different screens are. Until then this file answers one question - are these two frames the same
 * screen - and answers it without touching a taught row, a threshold or a step.
 *
 * Not for the main thread. [of] allocates a small bitmap and walks 72 pixels, and a caller that runs it per frame on
 * the UI thread would pay for it there. The callers that matter are the capture thread and a worker.
 */
/**
 * Where one pair of prints falls, as plain counts.
 *
 * The print is a gradient difference over the WHOLE screen: sixty-four bits, each saying the pixel on the
 * left is brighter than its neighbour on a 9x8 grid. The effect tolerance is a different measurement on a
 * different thing - a fraction of the cells that changed inside the press box - so a number here is not a
 * version of that one and nothing may read it as one. A change inside one button, which is what a working
 * press does, usually leaves the whole print identical; a background redrawing anywhere moves bits. Both
 * of those are true at once and neither line is wrong.
 *
 * So the report says the distribution and no verdict: how many pairs were identical, how many moved a
 * handful of bits, how many moved more, and how many presses had no touch frame to pair with at all. The
 * clustering work reads these numbers and picks its own threshold from real pairs on his own phone.
 *
 * Cropping the print to the press box was considered and not done: the frame kept before a press is a
 * 180-pixel-wide copy while the box is in the runner's own pixels, so the two crops would be cut at
 * different scales and the number would be worse than the whole-screen one.
 */
object PrintBuckets {
    /** The buckets, by how many bits differ. No word here means "the same screen". */
    const val TINY_MAX = 4
    const val MID_MAX = 16

    enum class Bucket { IDENTICAL, TINY, MID, BIG }

    fun of(ham: Int): Bucket = when {
        ham <= 0 -> Bucket.IDENTICAL
        ham <= TINY_MAX -> Bucket.TINY
        ham <= MID_MAX -> Bucket.MID
        else -> Bucket.BIG
    }
}

object FramePrint {

    /** One more column than bits, because a comparison needs a neighbour: 9 x 8 pixels give 8 x 8 bits. */
    const val WIDTH = 9
    const val HEIGHT = 8

    /** Bits in the fingerprint. */
    const val BITS = (WIDTH - 1) * HEIGHT

    /**
     * The fingerprint of a frame.
     *
     * The scaling is bilinear on purpose: a nearest-neighbour reduction of a 1200-pixel-wide frame to nine columns
     * samples nine pixels and calls it a screen, which turns a one-pixel difference into a whole column of bits.
     */
    fun of(frame: Bitmap): Long {
        val small = Bitmap.createScaledBitmap(frame, WIDTH, HEIGHT, true)
        return try {
            val grey = IntArray(WIDTH * HEIGHT)
            val row = IntArray(WIDTH)
            for (y in 0 until HEIGHT) {
                small.getPixels(row, 0, WIDTH, 0, y, WIDTH, 1)
                for (x in 0 until WIDTH) {
                    val c = row[x]
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    grey[y * WIDTH + x] = (r * 299 + g * 587 + b * 114) / 1000
                }
            }
            of(grey)
        } finally {
            if (small !== frame) small.recycle()
        }
    }

    /**
     * The fingerprint of a 9 x 8 greyscale reading, row by row.
     *
     * Pure, so the arithmetic can be tested without a bitmap: [grey] must hold [WIDTH] * [HEIGHT] values.
     */
    fun of(grey: IntArray): Long {
        require(grey.size == WIDTH * HEIGHT) {
            "a fingerprint needs ${WIDTH * HEIGHT} pixels, got ${grey.size}"
        }
        var hash = 0L
        var bit = 0
        for (y in 0 until HEIGHT) {
            for (x in 0 until WIDTH - 1) {
                val left = grey[y * WIDTH + x]
                val right = grey[y * WIDTH + x + 1]
                if (left > right) hash = hash or (1L shl bit)
                bit++
            }
        }
        return hash
    }

    /** How many bits two fingerprints differ in: 0 is the same screen, 64 is nothing in common. */
    fun distance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** The fingerprint as sixteen hex digits, for a log line or a test failure. */
    fun hex(hash: Long): String = String.format(java.util.Locale.US, "%016x", hash)
}
