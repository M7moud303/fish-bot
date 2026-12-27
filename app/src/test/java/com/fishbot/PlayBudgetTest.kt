package com.fishbot

import android.content.Context
import com.fishbot.record.PlayBudget
import com.fishbot.record.TodaySource
import com.fishbot.store.AccountStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * The play counter: per account, per day, and counted once.
 *
 * It measures and never decides - nothing in the app refuses a run for it - so the only things worth
 * asserting are the ones that make the number honest: two accounts are two histories, a new day starts
 * at zero, an aged-out day is dropped, and a run that ends through more than one door is still counted
 * once. That last one is the regression: abortRun leads to stopSelf and then onDestroy, and endMode can
 * run in the same session, so without zeroing the stamp the same minutes are added two or three times.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayBudgetTest {

    private fun ctx(): Context = org.robolectric.RuntimeEnvironment.getApplication()

    private fun today(): String = TodaySource.dayKey(ctx())

    @Test
    fun minutesAndEventsAreKeptPerAccount() {
        val day = today()
        PlayBudget.addMsFor(ctx(), day, "acc1", 90_000L)
        PlayBudget.addEventFor(ctx(), day, "acc1")
        assertEquals("a minute and a half is one whole minute", 1, PlayBudget.minutesFor(ctx(), day, "acc1"))
        assertEquals("one event", 1, PlayBudget.eventsFor(ctx(), day, "acc1"))

        assertEquals("the other account has played nothing", 0, PlayBudget.minutesFor(ctx(), day, "acc2"))
        assertEquals("and played no events", 0, PlayBudget.eventsFor(ctx(), day, "acc2"))
    }

    @Test
    fun aNewDayStartsAtZeroAndOldKeysArePruned() {
        val today = LocalDate.parse(today())
        val old = today.minusDays(PlayBudget.KEEP_DAYS + 6L).toString()

        PlayBudget.addMsFor(ctx(), old, "acc1", 600_000L)
        assertEquals("ten minutes on the old day", 10, PlayBudget.minutesFor(ctx(), old, "acc1"))

        // A write on today prunes what has aged out.
        PlayBudget.addMsFor(ctx(), today.toString(), "acc1", 60_000L)
        assertEquals("the aged-out day is gone", 0, PlayBudget.minutesFor(ctx(), old, "acc1"))
        assertEquals("and today has its own minute", 1, PlayBudget.minutesFor(ctx(), today.toString(), "acc1"))
    }

    @Test
    fun aKeyThatIsNotADayIsLeftAlone() {
        // A key this reader does not understand is not the same thing as a key that is too old.
        assertFalse(PlayBudget.isStale("not-a-day.acc1.ms", LocalDate.parse("2026-12-27")))
        assertTrue(PlayBudget.isStale("2026-01-01.acc1.ms", LocalDate.parse("2026-12-27")))
    }

    @Test
    fun oneRunIsCountedOnceEvenWhenTwoDoorsEndIt() {
        val before = PlayBudget.minutesFor(ctx(), today(), AccountStore.active(ctx()))

        PlayBudget.armRun(1_000L)
        // The run ends: abortRun counts it, and the service then reaches onDestroy, which counts again.
        PlayBudget.countRun(ctx(), 61_000L)
        PlayBudget.countRun(ctx(), 61_000L)

        val after = PlayBudget.minutesFor(ctx(), today(), AccountStore.active(ctx()))
        assertEquals("one minute of play, not two", before + 1, after)
    }

    @Test
    fun aClockThatWasNeverArmedCountsNothing() {
        val before = PlayBudget.minutesFor(ctx(), today(), AccountStore.active(ctx()))
        // A count with no run behind it - a service that stopped before any run started - adds nothing.
        PlayBudget.countRun(ctx(), 999_999L)
        assertEquals(before, PlayBudget.minutesFor(ctx(), today(), AccountStore.active(ctx())))
    }
}
