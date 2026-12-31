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
    fun oneBusySampleDoesNotSetTheFloor() {
        // A single idle pair taken while the screen was changing - a transition or a load is 200-765 on this scale -
        // used to set the floor to three times itself, and every press after it then read as "changed nothing": the
        // ladder pressed again and waited, and the run stopped saying the press changed nothing while it worked.
        NoiseFloor.observe(300)
        assertEquals("one sample is not a measurement", NoiseFloor.FIXED, NoiseFloor.threshold())
        // And the fixed floor holds until there is enough evidence: seven is still one short.
        NoiseFloor.reset()
        repeat(7) { NoiseFloor.observe(300) }
        assertEquals("seven is still under the count", NoiseFloor.FIXED, NoiseFloor.threshold())
    }

    @Test
    fun eightQuietSamplesDoSetIt() {
        repeat(8) { NoiseFloor.observe(20) }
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
