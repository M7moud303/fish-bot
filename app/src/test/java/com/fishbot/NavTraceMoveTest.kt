package com.fishbot

import com.fishbot.ui.NavTrace
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A window move's record is the move, and its drops are judged before they become the rate.
 *
 * Two defects, one shape: the record was measuring something other than what happened. It ended at
 * its own deadline instead of at the landing, so every move reported resume + the planned animation
 * + the slack - a 60ms build reported 480ms for a 280ms rise - and each frame gap was observed into
 * the median before it was compared with it, so one long build raised its own threshold and the
 * report printed a 200ms worst gap beside zero drops.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NavTraceMoveTest {

    @After
    fun off() {
        NavTrace.enabled = false
    }

    private fun step(expectedMs: Long = 280L): NavTrace.Step = NavTrace.Step(
        from = "home",
        target = "الأحداث والأوضاع",
        source = NavTrace.Source.TAP,
        expectedMs = expectedMs,
        windowAnim = "window open",
        activities = 1,
        animatorScale = 1f,
        inWindowSlide = true,
        commitNs = System.nanoTime()
    )

    @Test
    fun aGapIsJudgedBeforeItJoinsTheRate() {
        val s = step()
        // A 60Hz move: the session rate is 16.7, so a frame past 26ms is a drop.
        s.gap(16L)
        s.gap(16L)
        s.gap(16L)
        s.gap(200L)
        assertEquals("the long frame is a drop, not a new frame rate", 1, s.drops)
        assertEquals(200L, s.worstGapMs)
        // Observing it first made the median 200 and the threshold 320, so the same frame counted as
        // nothing at all: that is the 200ms worst gap beside zero drops in the report.
    }

    @Test
    fun theRecordEndsWhereTheMoveLanded() {
        NavTrace.enabled = true
        NavTrace.begin("الأحداث والأوضاع", NavTrace.Source.TAP, 280L, "window open", slide = true)
        Thread.sleep(30L)
        NavTrace.moved()
        val live = NavTrace.last()!!
        assertTrue(
            "the record is the move (about 30ms), not resume + 280 + 140",
            live.totalMs in 20L..200L
        )
        assertTrue("and it is marked landed, so the next frame closes it", live.landed)
    }
}
