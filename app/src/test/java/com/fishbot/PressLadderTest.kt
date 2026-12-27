package com.fishbot

import com.fishbot.record.PressLadder
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The wait climbs with each press that changed nothing, and stops at the same third tap.
 *
 * The gate's 700ms is a floor, not a rhythm: three dead taps at the same interval gave a slow screen
 * no more chance on the third than on the first. These are the numbers, and this test is what keeps
 * them from drifting apart in the middle of a frame path.
 */
class PressLadderTest {

    @Test
    fun theRungsAreSevenHundredTwoThousandFourThousand() {
        assertEquals(700L, PressLadder.gapMs(0))
        assertEquals(2_000L, PressLadder.gapMs(1))
        assertEquals(4_000L, PressLadder.gapMs(2))
    }

    @Test
    fun theStopIsStillTheThirdDeadTap() {
        assertEquals(
            "the stop does not move: three dead taps, as it was before the ladder",
            3,
            PressLadder.DEAD_TAPS_TO_STOP
        )
        assertEquals(
            "about seven seconds of the game being given a chance: two plus four, plus the floor",
            2_000L + 4_000L,
            PressLadder.gapMs(1) + PressLadder.gapMs(2)
        )
    }

    @Test
    fun aNumberPastTheTopOfTheLadderDoesNotCrash() {
        // The rung is read from a counter that the stop keeps below three, but a rung read from a
        // number nobody bounded must answer the slowest wait, not throw inside a frame.
        assertEquals(4_000L, PressLadder.gapMs(9))
        assertEquals("and a negative one is the floor", 700L, PressLadder.gapMs(-1))
    }
}
