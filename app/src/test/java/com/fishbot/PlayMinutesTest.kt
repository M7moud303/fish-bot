package com.fishbot

import com.fishbot.record.PlayBudget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * The report's minutes, cut at midnight and counted as played time.
 *
 * The number he sends used to be wall time added whole against the day it ended on: a run that played
 * fifteen minutes and sat through a ten-minute call added twenty-five, and a run from 23:50 to 00:10 put
 * all of its minutes on today while its lines before midnight stayed in yesterday's file. Both are
 * decided in [PlayBudget.splitPlayed], which is pure, so both are checked here without a phone.
 *
 * The wiring - reading the away time at the door that ends a run, and adding a killed run from its
 * record - needs a context and is not covered by this class.
 */
class PlayMinutesTest {

    private val start = Instant.parse("2026-12-29T23:50:00Z").toEpochMilli()
    private val midnight = Instant.parse("2026-12-30T00:00:00Z").toEpochMilli()
    private val end = Instant.parse("2026-12-30T00:10:00Z").toEpochMilli()

    /** The day rule as a function, which is the only thing the split needs to know about a calendar. */
    private fun dayOf(ms: Long): String = if (ms < midnight) "2026-12-29" else "2026-12-30"

    private fun split(from: Long, to: Long, played: Long) =
        PlayBudget.splitPlayed(from, to, played, ::dayOf)

    @Test
    fun aRunInsideOneDayIsOnePiece() {
        val ten = Instant.parse("2026-12-29T10:00:00Z").toEpochMilli()
        val quarter = Instant.parse("2026-12-29T10:15:00Z").toEpochMilli()
        val pieces = split(ten, quarter, 15 * 60_000L)
        assertEquals(1, pieces.size)
        assertEquals("2026-12-29", pieces[0].first)
        assertEquals(15 * 60_000L, pieces[0].second)
    }

    @Test
    fun aRunAcrossMidnightGivesEachDayItsShare() {
        // 20 minutes of wall clock across midnight, 15 of them played: each day gets its half.
        val pieces = split(start, end, 15 * 60_000L)
        assertEquals(2, pieces.size)
        assertEquals("2026-12-29", pieces[0].first)
        assertEquals("2026-12-30", pieces[1].first)
        assertEquals(7L * 60_000L + 30_000L, pieces[0].second)
        assertEquals(7L * 60_000L + 30_000L, pieces[1].second)
    }

    @Test
    fun theTwoHalvesAddUpToWhatOnePieceWouldHaveAdded() {
        // The whole point of the split: an odd number of milliseconds still lands exactly, once.
        val played = 100_0001L
        val pieces = split(start, end, played)
        assertEquals(played, pieces.sumOf { it.second })
        assertTrue(pieces.all { it.second > 0L })
    }

    @Test
    fun noPlayedTimeIsNoPiece() {
        assertEquals(0, split(start, end, 0L).size)
        assertEquals(0, split(start, end, -5L).size)
    }

    @Test
    fun aClockThatWentBackwardsIsOnePieceOnTheDayItWasCounted() {
        // Wall clock set back between the start and the count: there is no window to split, so the whole
        // time goes on the day of the counting moment - the second argument - and never on the start's.
        val pieces = split(end, start, 60_000L)
        assertEquals(1, pieces.size)
        assertEquals("2026-12-29", pieces[0].first)
        assertEquals(60_000L, pieces[0].second)
    }

    @Test
    fun aRunEndingExactlyAtMidnightStaysOnTheDayItPlayed() {
        val pieces = split(start, midnight, 10 * 60_000L)
        assertEquals(1, pieces.size)
        assertEquals("2026-12-29", pieces[0].first)
        assertEquals(10 * 60_000L, pieces[0].second)
    }

    @Test
    fun aRunAcrossTheHourHeSetSplitsThereAndNotAtMidnight() {
        // The same twenty minutes, but the app's day now starts at 06:00: the minutes before it belong to the day
        // that is closing and the ones after it to the new one. At hour 0 the whole run landed on one key.
        val before = Instant.parse("2026-12-30T05:50:00Z").toEpochMilli()
        val boundary = Instant.parse("2026-12-30T06:00:00Z").toEpochMilli()
        val after = Instant.parse("2026-12-30T06:10:00Z").toEpochMilli()
        fun keyAt(ms: Long): String = if (ms < boundary) "2026-12-29" else "2026-12-30"

        val pieces = PlayBudget.splitPlayed(before, after, 15 * 60_000L, ::keyAt)

        assertEquals(2, pieces.size)
        assertEquals("2026-12-29", pieces[0].first)
        assertEquals("2026-12-30", pieces[1].first)
        assertEquals(15 * 60_000L, pieces.sumOf { it.second })
        // `dayKeyAt` itself is not asserted here: it takes the phone's own zone, so what it answers depends on where
        // the machine running the test is - the split above is the part that can be pinned, and it is the part the
        // budget actually uses.
    }
}
