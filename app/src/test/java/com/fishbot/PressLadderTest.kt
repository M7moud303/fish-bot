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
    fun theRungsAreSevenHundredAndTwoSeconds() {
        assertEquals(700L, PressLadder.gapMs(0))
        assertEquals(2_000L, PressLadder.gapMs(1))
        assertEquals("the top rung is the last one: the ladder is capped", 2_000L, PressLadder.gapMs(2))
    }

    @Test
    fun theRunStopsOnTheSecondDeadPress() {
        // The second press is the one that lands wherever the button was, and on a screen that has just
        // opened a purchase sheet that is the press that could spend his gold. Until a taught step can
        // say it is a spend control, the ladder stops at two.
        assertEquals(2, PressLadder.DEAD_TAPS_TO_STOP)
        assertEquals(
            "one extra press and no third: two seconds after the first dead press",
            2_000L,
            PressLadder.gapMs(1)
        )
    }

    @Test
    fun aNumberPastTheTopOfTheLadderDoesNotCrash() {
        // The rung is read from a counter that the stop keeps below three, but a rung read from a
        // number nobody bounded must answer the slowest wait, not throw inside a frame.
        assertEquals(2_000L, PressLadder.gapMs(9))
        assertEquals("and a negative one is the floor", 700L, PressLadder.gapMs(-1))
    }
}
