package com.fishbot

import com.fishbot.record.FarmBook
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A restart inherits the ceiling and the hour, because they are what bounds the spending.
 *
 * Thirty runs of a mode per day, not thirty per farm: a ceiling that resets whenever the OS kills the
 * app cannot bound a loop that buys attempts.
 */
class FarmBookTest {

    private val minute = 60_000L

    @Test
    fun aRestartInsideTheHourInheritsItsRuns() {
        val now = 1_000_000L
        assertEquals(
            FarmBook.Stored(5, now - 40 * minute),
            FarmBook.resume(FarmBook.Stored(5, now - 40 * minute), now, ceiling = 30, budgetMs = 60 * minute)
        )
    }

    @Test
    fun aRestartAfterTheHourIsSpent() {
        val now = 1_000_000L
        assertEquals(
            "an hour that already ran out comes back spent, not as a new one",
            FarmBook.Stored(30, now - 180 * minute),
            FarmBook.resume(FarmBook.Stored(5, now - 180 * minute), now, ceiling = 30, budgetMs = 60 * minute)
        )
    }

    @Test
    fun aModeThatHasNotRunTodayStartsAtZero() {
        val now = 1_000_000L
        assertEquals(
            FarmBook.Stored(0, now),
            FarmBook.resume(FarmBook.Stored(0, 0L), now, ceiling = 30, budgetMs = 60 * minute)
        )
    }
}
