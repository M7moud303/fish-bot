package com.fishbot

import com.fishbot.ui.NavTrace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * A move's planned frame count comes from the middle of its own frame gaps, not their mean.
 *
 * The mean of a move's frames is dragged by the one long frame nearly every move has, so a move
 * that kept its rate was reported as having drawn a third fewer frames than it did. These assert
 * the number the report divides by, on the move record itself.
 */
class NavPlannedFramesTest {

    private fun move(plannedMs: Long, gaps: List<Long>): NavTrace.DeckMove {
        val m = NavTrace.DeckMove(
            fromPage = 0,
            toPage = 1,
            source = NavTrace.Source.SWIPE,
            plannedMs = plannedMs,
            actualMs = gaps.sum(),
            frames = gaps.size,
            worstGapMs = gaps.maxOrNull() ?: 0L,
            restarts = 0,
            releaseVelocity = 0f
        )
        for (gap in gaps) m.observeGap(gap)
        return m
    }

    @Test
    fun oneLongFrameDoesNotCutThePlannedFrames() {
        // Seven frames at 8ms and one at 40ms. The middle gap is 8, so a 260ms move planned 32.
        val m = move(260L, listOf(8L, 8L, 8L, 8L, 8L, 8L, 8L, 40L))
        assertEquals(8f, m.medianFrameMs(), 0.001f)
        assertEquals(32, m.plannedFrames)
        // The mean of these gaps is 12ms, which planned 21 frames and so called a move that kept
        // its rate a move that dropped a third of them. That number is what this replaces.
        assertNotEquals(21, m.plannedFrames)
    }

    @Test
    fun theRingKeepsTheLastEightGaps() {
        // The two bad frames are older than the eight the ring keeps: the move settled down, and
        // the rate it is reported at is the one it finished at.
        val m = move(260L, listOf(60L, 60L, 8L, 8L, 8L, 8L, 8L, 8L, 8L, 8L))
        assertEquals(8f, m.medianFrameMs(), 0.001f)
        assertEquals(32, m.plannedFrames)
    }

    @Test
    fun beforeAnyGapTheSessionRateIsTheFallback() {
        val m = move(260L, emptyList())
        assertEquals(NavTrace.frameMs, m.medianFrameMs(), 0.001f)
        assertEquals((260L / NavTrace.frameMs).toInt(), m.plannedFrames)
    }
}
