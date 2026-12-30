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
 * Where one pair of prints falls, and the line that counts them.
 *
 * The numbers the learning layer will be built on, said before anything is built on them: how many pairs
 * of frames came out close, how many came out clearly apart, and how many presses had no touch frame at
 * all. Two of those three are evidence; the third is a hole, and it is counted separately so it cannot be
 * read as "identical" - which is exactly what a fabricated pair used to say.
 *
 * The boundary is a STARTING threshold, not a conversion of anything. It is not the effect tolerance and
 * must not be described as one: the tolerance is measured on the press box and the print is taken over the
 * whole screen, and delta is the fraction of cells that changed while ham is the number of differing bits
 * between horizontal neighbours - different statistics, not two versions of one. A press on a small button
 * changes the whole box (effect=changed) and may move two or four bits of the print; a background redrawing
 * away from the box gives saw-same with a large ham. The two lines answer different questions and can
 * disagree on the same press, which is why they are reported apart.
 *
 * The number here is where the clustering work starts, and it is meant to be set from real pairs on his own
 * phone. The buckets live here because that work reads the same numbers.
 */
object PrintBuckets {
    /**
     * The most differing bits a pair may have and still be counted near.
     *
     * A starting value, taken from the effect tolerance only as a familiar scale - eight per cent of a
     * print's bits - and to be tuned from the pairs his own phone produces. See the note above: it is not
     * a conversion, and nothing downstream may treat it as one.
     */
    val NEAR_MAX: Int = Math.round(0.08f * FramePrint.BITS)

    /** A pair of prints: near enough to be the same screen, clearly apart, or not measured at all. */
    enum class Bucket { NEAR, FAR, NONE }

    fun of(ham: Int): Bucket = if (ham <= NEAR_MAX) Bucket.NEAR else Bucket.FAR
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
