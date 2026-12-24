package com.fishbot

import com.fishbot.record.StepCandidate
import com.fishbot.record.StepMerge
import com.fishbot.record.StepVerify
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The second half of the merge decision: the pictures themselves.
 *
 * The hash is only a filter. These tests are about the case that matters - two pictures close
 * enough on the hash to look like one button, far enough apart on the pixels to be two different
 * buttons - because a merge there would leave a taught row playing a picture it never taught.
 */
class StepVerifyTest {

    private val size = com.fishbot.record.StepVerify.SIZE

    /** A grey picture with a little detail, so the average hash has something to read. */
    private fun picture(darkCell: Int = -1): IntArray {
        val grey = IntArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                // A soft diagonal gradient: bright at the top left, dark at the bottom right.
                grey[y * size + x] = 40 + ((x + y) * 40 / size)
            }
        }
        if (darkCell >= 0) {
            // A small block turned black: a different glyph on the same plate, a few pixels wide.
            val cx = (darkCell % 8) * (size / 8)
            val cy = (darkCell / 8) * (size / 8)
            for (y in cy until (cy + 4).coerceAtMost(size)) {
                for (x in cx until (cx + 4).coerceAtMost(size)) grey[y * size + x] = 0
            }
        }
        return grey
    }

    @Test
    fun theSamePictureTwiceIsTheSamePicture() {
        assertTrue(StepVerify.samePicture(picture(), picture()))
    }

    @Test
    fun aPictureFarApartIsNotTheSamePicture() {
        val a = IntArray(size * size) { 30 }
        val b = IntArray(size * size) { 220 }
        assertFalse(StepVerify.samePicture(a, b))
    }

    @Test
    fun aPictureOfAnotherSizeIsNeverTheSamePicture() {
        assertFalse(StepVerify.samePicture(IntArray(size * size) { 100 }, IntArray(16 * 16) { 100 }))
    }

    /**
     * The case the whole check exists for: one 4x4 block of the picture changed. The average hash
     * barely moves - one cell of sixty-four, well inside the four bits the grouping allows - while
     * the picture itself has a cell that is nowhere near the original.
     */
    @Test
    fun aButtonWithADifferentGlyphPassesTheHashAndFailsThePicture() {
        val one = picture()
        val other = picture(darkCell = 0)
        val oneHash = StepMerge.hashOfGrey(one)
        val otherHash = StepMerge.hashOfGrey(other)

        // The hash cannot tell them apart on its own: it would group them.
        val distance = StepMerge.distance(oneHash, otherHash)
        assertTrue("hash distance $distance is inside the merge gate", distance <= StepMerge.MAX_DISTANCE)

        // The pictures can, and do.
        assertFalse(StepVerify.samePicture(one, other))
    }

    @Test
    fun theMergeGateAndThePictureGateAgreeOnTheSameStepTwice() {
        // Same row taught twice, one picture a re-render of the other: both gates pass, so the
        // merge goes through.
        val one = picture()
        val reRendered = picture().also { it[0] = it[0] + 2 }
        assertTrue(
            StepMerge.distance(
                StepMerge.hashOfGrey(one),
                StepMerge.hashOfGrey(reRendered)
            ) <= StepMerge.MAX_DISTANCE
        )
        assertTrue(StepVerify.samePicture(one, reRendered))
    }

    @Test
    fun aDegeneratePictureHasNoHashSoItIsNeverGrouped() {
        // A flat picture cannot tell anything from anything: no bits, no hash, no merge.
        val flat = IntArray(size * size) { 128 }
        assertTrue(StepMerge.hashOfGrey(flat) == 0L)
        assertTrue(StepMerge.clusters(listOf(candidate("a", 0L), candidate("b", 0L))).isEmpty())
    }

    private fun candidate(owner: String, hash: Long) =
        StepCandidate(owner, "path", 0, 2, "path-0", hash, "tap", false)
}
