package com.fishbot

import com.fishbot.record.FlowState
import com.fishbot.record.HoldPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The hold is per event, and it depends on how the last run ended.
 *
 * Nothing reads this yet: the queue takes one hold for the whole run, and that number is
 * [HoldPolicy.AFTER_DONE_MS] so the pacing lives in one place. These pin the answer the wire will use.
 */
class HoldPolicyTest {

    @Test
    fun aFinishedEventWaits() {
        assertEquals(HoldPolicy.AFTER_DONE_MS, HoldPolicy.holdMs(FlowState.DONE))
        assertEquals(30L, HoldPolicy.minutes(HoldPolicy.AFTER_DONE_MS))
    }

    @Test
    fun anEventThatFailedOrNeverRanIsNotHeldBack() {
        // The failure count benches a broken row after three; a lockout on top of it only delays the retry
        // the count exists to make happen, and leaves him watching a bot that does nothing about it.
        assertEquals(0L, HoldPolicy.holdMs(FlowState.PENDING))
        assertEquals(0L, HoldPolicy.holdMs(FlowState.UNCONFIRMED))
        assertEquals(0L, HoldPolicy.holdMs("anything else"))
    }
}
