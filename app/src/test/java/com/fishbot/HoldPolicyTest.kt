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
        // A run that failed after the finish is that failed run, not the finish.
        assertEquals(0L, HoldPolicy.holdFor(finishedAt = 1_000L, lastRunAt = 21_000L))
    }

    @Test
    fun aCleanFinishWhoseStampIsAFewMillisecondsLaterStillHolds() {
        // lastRunAt is written when the result is recorded, and markFinished runs first: the finish is a few
        // milliseconds EARLIER than the last run on every clean finish. A strict comparison answered "not this run"
        // and the hold never fired at all.
        val finishedAt = 1_000_000L
        assertEquals(HoldPolicy.AFTER_DONE_MS, HoldPolicy.holdFor(finishedAt, finishedAt + 3))
        assertEquals(finishedAt, HoldPolicy.held(finishedAt, finishedAt + 3).from)
        // And a failed run twenty seconds later is its own run: he watched a row finish and tried it again, which is
        // the ordinary sequence, and holding it for the half hour would tell him to wait after a run that failed.
        assertEquals(HoldPolicy.AFTER_OTHER_MS, HoldPolicy.holdFor(finishedAt, finishedAt + 20_000))
        assertEquals(finishedAt + 20_000, HoldPolicy.held(finishedAt, finishedAt + 20_000).from)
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
