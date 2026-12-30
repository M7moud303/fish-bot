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
    fun theRungsAreSevenHundredAndFourSeconds() {
        // Four seconds, not two, since 1c3481a2 - "the dead-tap ladder waits four seconds, and its stop
        // names the wait it made". The test kept the old number and would have gone red on the day the
        // suite first ran.
        assertEquals(700L, PressLadder.gapMs(0))
        assertEquals(4_000L, PressLadder.gapMs(1))
        assertEquals("the top rung is the last one: the ladder is capped", 4_000L, PressLadder.gapMs(2))
    }

    @Test
    fun theRunStopsOnTheSecondDeadPress() {
        // For a one-shot step the second judgment is the same press judged again after the wait, so no
        // second touch ever leaves: the screen gets the time, not the press.
        assertEquals(2, PressLadder.DEAD_TAPS_TO_STOP)
        assertEquals(
            "one extra press and no third: four seconds after the first dead press (1c3481a2)",
            4_000L,
            PressLadder.gapMs(1)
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
