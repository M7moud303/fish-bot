package com.fishbot

import com.fishbot.ui.NavTrace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rate a move is measured against is the rate it ran at.
 *
 * The threshold used to be read once at install from the display's refresh rate and then applied to
 * every move for the rest of the session. A 120Hz reading gave a 13ms threshold, so on a panel that
 * settled at 60 every ordinary 16.7ms frame counted as a drop and a perfect 260ms move reported
 * 15/32 frames. These are the numbers that failure turns into.
 */
class NavTraceFrameRateTest {

    @Test
    fun aSixtyHertzMoveIsMeasuredAtSixty() {
        val frameMs = NavTrace.frameMsOf(listOf(17L, 16L, 16L, 17L), 8.33f)
        // The upper median on an even count: with four gaps the higher one wins, so the drop
        // threshold lands at 27ms rather than 25. That is the deliberate bias toward the app the
        // systems track recorded - a frame is called a drop only when it is clearly past the rate -
        // and it shrinks as the count grows. Asserting 16 here was asserting a tie-break the code
        // does not make.
        assertEquals("the upper median gap on an even count", 17f, frameMs, 0f)
        assertEquals(27L, NavTrace.dropMsOf(frameMs))
        assertTrue("a 17ms frame is not a drop at 60Hz", 17L <= NavTrace.dropMsOf(frameMs))
    }

    @Test
    fun aOneTwentyHertzMoveIsMeasuredAtOneTwenty() {
        val frameMs = NavTrace.frameMsOf(listOf(8L, 9L, 8L, 8L), 16.7f)
        assertEquals(8f, frameMs, 0f)
        assertEquals(12L, NavTrace.dropMsOf(frameMs))
        assertTrue("a 17ms frame is a drop at 120Hz", 17L > NavTrace.dropMsOf(frameMs))
    }

    @Test
    fun oneLongFrameDoesNotMoveTheRate() {
        // A single 40ms frame in a 60Hz run is a drop, not a new frame rate.
        val frameMs = NavTrace.frameMsOf(listOf(16L, 17L, 40L, 16L, 17L), 8.33f)
        assertEquals(17f, frameMs, 0f)
        assertTrue("and it is counted as one", 40L > NavTrace.dropMsOf(frameMs))
    }

    @Test
    fun noGapsYetFallsBackToTheDisplay() {
        assertEquals(16.7f, NavTrace.frameMsOf(emptyList(), 16.7f), 0f)
        assertEquals(26L, NavTrace.dropMsOf(16.7f))
    }
}
