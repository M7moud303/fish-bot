package com.fishbot

import com.fishbot.ui.PageDeck
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A move's clock starts on its own first frame, not on the call that asked for it.
 *
 * The zero used to be taken before the first frame was posted, so a first frame that arrived 100ms
 * late put the page a third of the way across the moment it was first seen - a slow build did not
 * delay the move, it deleted the beginning of it. 130ms into a 260ms move is half way; that is what
 * these pin.
 */
class PageDeckProgressTest {

    private val firstFrame = 5_000_000_000L

    @Test
    fun theFirstFrameIsTheStartOfTheMove() {
        // The old formula, with the call 100ms before this frame, gave 0.385 here.
        assertEquals(0.0, PageDeck.progressAt(firstFrame, firstFrame, 260L), 0.0)
    }

    @Test
    fun halfTheMoveIsHalfWayAlong() {
        assertEquals(0.5, PageDeck.progressAt(firstFrame + 130_000_000L, firstFrame, 260L), 0.001)
    }

    @Test
    fun theMoveStopsAtItsEnd() {
        assertEquals(1.0, PageDeck.progressAt(firstFrame + 400_000_000L, firstFrame, 260L), 0.0)
    }

    @Test
    fun aMoveWithNoTimeIsAtItsStart() {
        assertEquals(0.0, PageDeck.progressAt(firstFrame + 50_000_000L, firstFrame, 0L), 0.0)
    }
}
