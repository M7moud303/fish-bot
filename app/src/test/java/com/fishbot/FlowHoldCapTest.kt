package com.fishbot

import com.fishbot.record.holdAllowanceMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cap on the time a run may spend holding, and the reason it stops at it.
 *
 * A hold is time away, so it spends neither the run's budget nor its played-time ceiling - which is why it needs a
 * cap of its own: an event that gets played cools again, so a run could hold, play a few seconds, hold again, and sit
 * on his screen for tens of hours with nothing saying why. Sixty minutes across the run, and then it stops with its
 * own sentence: it waited as long as it is allowed to, which is neither the event's fault nor "nothing on screen".
 */
class FlowHoldCapTest {

    private val cap = 60 * 60_000L

    @Test
    fun aHoldThatWouldCrossTheCapClosesAtIt() {
        // Fifty-nine minutes spent: one minute of waiting left, so the last hold is cut to that and the run closes
        // at the cap rather than after it.
        val allowance = holdAllowanceMs(59 * 60_000L, cap)
        assertEquals(60_000L, allowance)
        val spent = 59 * 60_000L
        // Five more minutes of hold would cross it: what is added is the allowance, not the five.
        assertEquals(cap, spent + minOf(5 * 60_000L, allowance))
        assertTrue("and the next pass has nothing left to spend", holdAllowanceMs(cap, cap) <= 0L)
        assertTrue("nor past it", holdAllowanceMs(cap + 1_000L, cap) <= 0L)
    }

    @Test
    fun holdsUnderTheCapAreUnaffected() {
        val allowance = holdAllowanceMs(20 * 60_000L, cap)
        assertEquals(40 * 60_000L, allowance)
        // A five-minute hold is added whole, because it fits.
        assertEquals(5 * 60_000L, minOf(5 * 60_000L, allowance))
        // And a run that has not held at all has the whole cap.
        assertEquals(cap, holdAllowanceMs(0L, cap))
    }
}
