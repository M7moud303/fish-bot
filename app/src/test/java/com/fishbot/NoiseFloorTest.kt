package com.fishbot

import com.fishbot.capture.NoiseFloor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The measured screen noise, and the one direction it is allowed to move in.
 *
 * A floor that is too low turns a dead tap into a success, so a learned value may only ever raise
 * the threshold. These tests hold that line.
 */
class NoiseFloorTest {

    @Before
    fun clear() = NoiseFloor.reset()

    @Test
    fun withNothingMeasuredTheFixedFloorIsUsed() {
        assertEquals(NoiseFloor.FIXED, NoiseFloor.threshold())
    }

    @Test
    fun aQuietScreenNeverLowersTheThreshold() {
        // The screen barely moves between frames: the learned floor is well under the fixed one,
        // and the fixed one wins. A quiet screen must never make the bot easier to fool.
        repeat(10) { NoiseFloor.observe(2) }
        assertEquals(NoiseFloor.FIXED, NoiseFloor.threshold())
    }

    @Test
    fun aScreenThatMovesOnItsOwnRaisesTheThreshold() {
        // Water animating under the tap is exactly the case the fixed threshold got wrong.
        repeat(10) { NoiseFloor.observe(20) }
        assertTrue(NoiseFloor.threshold() > NoiseFloor.FIXED)
        assertEquals(60, NoiseFloor.threshold())
    }

    @Test
    fun theMeasureIsOfRecentFramesOnly() {
        repeat(60) { NoiseFloor.observe(30) }
        assertEquals(40, NoiseFloor.sampleCount())
        NoiseFloor.reset()
        assertEquals(NoiseFloor.FIXED, NoiseFloor.threshold())
    }
}
