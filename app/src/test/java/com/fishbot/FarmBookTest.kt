package com.fishbot

import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.FarmBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
        // A real stamp: with now = 1,000,000 the start forty minutes back is negative, and resume()
        // answers a fresh book for any start that is not a time at all, so the ceiling was never
        // reached - the fixture could not fail for the reason the test names.
        val now = 1_000_000_000L
        assertEquals(
            FarmBook.Stored(5, now - 40 * minute),
            FarmBook.resume(FarmBook.Stored(5, now - 40 * minute), now, ceiling = 30, budgetMs = 60 * minute)
        )
    }

    @Test
    fun aRestartAfterTheHourIsSpent() {
        // A real stamp: with now = 1,000,000 the start below is negative, and resume() answers a
        // fresh book for any start that is not a time at all - which made this assertion impossible
        // to reach rather than wrong about the rule.
        val now = 1_000_000_000L
        assertEquals(
            "an hour that already ran out comes back spent, not as a new one",
            FarmBook.Stored(30, now - 180 * minute),
            FarmBook.resume(FarmBook.Stored(5, now - 180 * minute), now, ceiling = 30, budgetMs = 60 * minute)
        )
    }

    /**
     * The day key is a calendar day, and it was not one before: the caller passed
     * SystemClock.elapsedRealtime(), so the key was 1970-01-01 plus uptime and rolled over every 24
     * hours of uptime instead of at midnight.
     */
    @Test
    fun theDayKeyIsTheCalendarDay() {
        val noon = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 12)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val hour = 60 * minute
        assertEquals(
            "two moments on the same calendar day are the same day",
            FarmBook.key("mode-1", "acc1", noon),
            FarmBook.key("mode-1", "acc1", noon + 11 * hour)
        )
        assertNotEquals(
            "a day later is another day",
            FarmBook.key("mode-1", "acc1", noon),
            FarmBook.key("mode-1", "acc1", noon + 24 * hour)
        )
    }

    /**
     * The reboot case: an hour stored before the phone was off comes back spent for that day, and it
     * is the wall clock that says so. With elapsedRealtime the fresh boot's small number was compared
     * against a pre-reboot start and the hour read as finished, so the mode never ran again.
     */
    @Test
    fun theCeilingIsOneAccountsDayAndNotTheApps() {
        // The mode id is shared by every account and the ceiling was keyed by mode and day alone, so a
        // farm on account 2 was refused with «خلصت السقف» after account 1 had spent it - and the advice
        // on that line raised the ceiling for both.
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val now = System.currentTimeMillis()
        FarmBook.write(ctx, "play-raid", "acc1", FarmBook.Stored(30, now), now)
        assertEquals(30, FarmBook.read(ctx, "play-raid", "acc1", now).runs)
        assertEquals(0, FarmBook.read(ctx, "play-raid", "acc2", now).runs)
    }

    @Test
    fun anHourStoredBeforeARebootIsSpentNotRestarted() {
        val start = 1_767_225_600_000L
        val afterReboot = start + 3 * 60 * minute
        assertEquals(
            FarmBook.Stored(30, start),
            FarmBook.resume(FarmBook.Stored(5, start), afterReboot, ceiling = 30, budgetMs = 60 * minute)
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
