package com.fishbot

import com.fishbot.capture.ScreenDiff
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The measurement behind the noise floor: how much two frames differ, in the units the screen-diff
 * comparison uses (the sum of the three channel differences, out of 765).
 *
 * It is a pure function over sampled frames, which is the whole reason it exists in this shape: the
 * number that decides whether a tap did anything can be tested without a screen.
 */
class ScreenDiffSampleTest {

    private fun frame(value: Int, size: Int = 24 * 48 * 9) = IntArray(size) { value }

    @Test
    fun twoIdenticalFramesDifferByNothing() {
        assertEquals(0, ScreenDiff.maxCellDiff(frame(0xFF102030.toInt()), frame(0xFF102030.toInt())))
    }

    @Test
    fun theWorstCellIsWhatIsReported() {
        val before = frame(0xFF000000.toInt())
        val after = frame(0xFF000000.toInt())
        // One cell moves a lot, everything else stays: the answer is the cell, not the average.
        after[5] = 0xFFFFFFFF.toInt()
        assertEquals(255 + 255 + 255, ScreenDiff.maxCellDiff(before, after))
    }

    @Test
    fun aSmallMoveEverywhereIsStillOneNumber() {
        val before = frame(0xFF404040.toInt())
        val after = frame(0xFF464646.toInt())
        // Six on each channel, in every cell.
        assertEquals(18, ScreenDiff.maxCellDiff(before, after))
    }

    @Test
    fun framesOfDifferentSizesAreNotCompared() {
        assertEquals(-1, ScreenDiff.maxCellDiff(frame(0, 18), frame(0, 27)))
    }
}
