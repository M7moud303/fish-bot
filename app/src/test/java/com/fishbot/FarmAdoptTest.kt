package com.fishbot

import com.fishbot.record.FarmBook
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Which book a restart inherits when the farm's window crossed the boundary its keys are filed by.
 *
 * The write files a round under the day the window STARTED, so a farm begun at 23:50 is yesterday's book after
 * midnight. Reading only today's key found nothing there and handed back a fresh ceiling: the cap he set was spent
 * twice in one night, on the loop that runs unattended. This pins the choice, including the condition that keeps the
 * older book from swallowing today's ceiling once its own window is over.
 */
class FarmAdoptTest {

    private val minute = 60_000L
    private val budget = 60 * minute
    private val now = 1_767_225_600_000L

    @Test
    fun todaysBookIsTakenWhenItHasStarted() {
        val today = FarmBook.Stored(3, now - 5 * minute)
        assertEquals(
            today,
            FarmBook.adopt(today, FarmBook.Stored(9, now - 40 * minute), now, budget)
        )
    }

    @Test
    fun yesterdaysBookIsTakenWhileItIsInsideItsBudget() {
        // The 3/5-across-midnight case: today's key is empty because the window began before the boundary, and the
        // book it filed is still inside its hour, so the restart continues with two rounds left rather than five.
        val yesterday = FarmBook.Stored(3, now - 40 * minute)
        assertEquals(
            yesterday,
            FarmBook.adopt(FarmBook.Stored(0, 0L), yesterday, now, budget)
        )
    }

    @Test
    fun yesterdaysBookPastItsBudgetLeavesTodayFresh() {
        // resume keeps the count after a window is over, so adopting this one would spend today's ceiling on
        // yesterday's rounds. Past its budget the older book is history, and today starts at zero.
        val spent = FarmBook.Stored(5, now - 90 * minute)
        assertEquals(
            FarmBook.Stored(0, 0L),
            FarmBook.adopt(FarmBook.Stored(0, 0L), spent, now, budget)
        )
    }

    @Test
    fun aStartThatIsNotATimeIsNotAdopted() {
        // A stamp in the future is not an hour that has run: the age is negative and the book is not inherited.
        assertEquals(
            FarmBook.Stored(0, 0L),
            FarmBook.adopt(FarmBook.Stored(0, 0L), FarmBook.Stored(4, now + 5 * minute), now, budget)
        )
    }

    @Test
    fun neitherBookStartedIsEmpty() {
        assertEquals(
            FarmBook.Stored(0, 0L),
            FarmBook.adopt(FarmBook.Stored(0, 0L), FarmBook.Stored(0, 0L), now, budget)
        )
    }
}
