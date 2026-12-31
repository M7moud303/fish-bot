package com.fishbot

import com.fishbot.record.HoldPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The hold is per event, depends on how the last run ended, and is measured from the finish.
 *
 * The queue reads it through [HoldPolicy.held], which carries the moment as well as the length: measuring the half
 * hour from the start of the run spent it before a long run even ended.
 */
class HoldPolicyTest {

    @Test
    fun aFinishedEventWaits() {
        assertEquals(HoldPolicy.AFTER_DONE_MS, HoldPolicy.holdFor(finishedAt = 1_000L, lastRunAt = 1_000L))
        assertEquals(30L, HoldPolicy.minutes(HoldPolicy.AFTER_DONE_MS))
    }

    @Test
    fun anEventThatFailedOrNeverRanIsNotHeldBack() {
        // The failure count benches a broken row after three; a lockout on top of it only delays the retry
        // the count exists to make happen, and leaves him watching a bot that does nothing about it.
        assertEquals(0L, HoldPolicy.holdFor(finishedAt = 0L, lastRunAt = 5_000L))
        // A finish before the last run is a run after the finish that failed: the day's word is not the record.
        assertEquals(0L, HoldPolicy.holdFor(finishedAt = 1_000L, lastRunAt = 5_000L))
    }

    @Test
    fun theHoldIsMeasuredFromTheFinishNotFromTheStart() {
        val lastRunAt = 1_000_000L
        val finishedAt = lastRunAt + 25 * 60_000L
        val held = HoldPolicy.held(finishedAt, lastRunAt)
        assertEquals(HoldPolicy.AFTER_DONE_MS, held.ms)
        assertEquals("the half hour starts at the finish", finishedAt, held.from)
        // And with nothing finished, the moment is the last run, which is what the old code assumed for both.
        assertEquals(lastRunAt, HoldPolicy.held(0L, lastRunAt).from)
        assertEquals(0L, HoldPolicy.held(0L, lastRunAt).ms)
    }
}
