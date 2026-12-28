package com.fishbot

import com.fishbot.record.RunClock
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A run's age is the time it played, not the time the phone was on.
 *
 * The budget and the ceiling already subtracted the world's absence and the number the card showed
 * did not, so a run that played fifteen minutes and sat through a ten-minute call read as twenty-five.
 */
class RunClockTest {

    @Test
    fun thePauseIsNotPlayedTime() {
        // Started at 1,000; now 25 minutes later, of which 10 were a call.
        assertEquals(15 * 60_000L, RunClock.playedMs(1_000L + 25 * 60_000L, 1_000L, 10 * 60_000L))
    }

    @Test
    fun noPauseIsTheWholeRun() {
        assertEquals(60_000L, RunClock.playedMs(61_000L, 1_000L, 0L))
    }

    @Test
    fun aRunThatHasNotStartedIsZero() {
        assertEquals(0L, RunClock.playedMs(50_000L, 0L, 0L))
    }

    @Test
    fun aPauseLongerThanTheRunIsStillZero() {
        // The away clock can only be as long as the run, but a stamp from before the start must never
        // come out as a negative age on the card.
        assertEquals(0L, RunClock.playedMs(10_000L, 20_000L, 5_000L))
        assertEquals(0L, RunClock.playedMs(60_000L, 1_000L, 90_000L))
    }
}
