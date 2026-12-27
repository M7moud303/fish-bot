package com.fishbot

import com.fishbot.capture.ScreenDiff
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An unchanged screen does not get searched twice.
 *
 * The rescan runs every fifteen seconds over every taught event, and its answer is a pure function of the
 * frame and the pictures: an identical frame gets an identical answer. So the frames are compared first,
 * and a screen whose worst cell has not moved beyond the noise floor is not searched at all.
 */
class ScanNeededTest {

    private val floor = 40

    private fun samples(vararg cells: Int) = cells

    @Test
    fun anIdenticalScreenNeedsNoScan() {
        val frame = intArrayOf(0xFF102030.toInt(), 0xFFE8C050.toInt(), 0xFF204060.toInt())
        assertFalse(ScreenDiff.scanNeeded(frame.copyOf(), frame, floor))
    }

    @Test
    fun aChangeWithinTheNoiseFloorIsStillTheSameScreen() {
        // Ten steps of difference in one channel is what a quiet screen does on its own.
        val before = intArrayOf(0xFF102030.toInt())
        val after = intArrayOf(0xFF102A30.toInt())
        assertFalse(ScreenDiff.scanNeeded(before, after, floor))
    }

    @Test
    fun aChangeBeyondTheNoiseFloorNeedsTheScan() {
        // A button appearing, a panel opening, a row moving: one cell jumps far past the floor.
        val before = intArrayOf(0xFF102030.toInt())
        val after = intArrayOf(0xFFF0F0F0.toInt())
        assertTrue(ScreenDiff.scanNeeded(before, after, floor))
    }

    @Test
    fun withNothingToCompareWithTheScanRuns() {
        // No sample from last time, or one of a different size: that is not evidence of a quiet screen.
        assertTrue(ScreenDiff.scanNeeded(null, intArrayOf(0xFF102030.toInt()), floor))
        assertTrue(ScreenDiff.scanNeeded(intArrayOf(1, 2), intArrayOf(0xFF102030.toInt()), floor))
        assertTrue("an empty frame proves nothing", ScreenDiff.scanNeeded(intArrayOf(), intArrayOf(), floor))
    }
}
