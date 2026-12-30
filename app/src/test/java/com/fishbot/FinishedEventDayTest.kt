package com.fishbot

import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.FlowState
import com.fishbot.record.PlayBudget
import com.fishbot.record.TodaySource
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * An event counts on the day it finished, and the minutes it was part of count on the days they fell in.
 *
 * A run that crossed midnight pinned its marks to the day it began, and the event count followed the pin
 * while the minutes were cut across both days - so at 00:15 the page read «N دقيقة · 0 حدث» about a run that
 * had played two. The count follows the clock now, which is the day the event finished and the day the page
 * asks about.
 */
class FinishedEventDayTest {

    private val account = "daytest"

    @Test
    fun anEventFinishedAfterMidnightCountsOnTheDayItFinished() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val today = TodaySource.dayKey(context)
        val yesterday = java.time.LocalDate.parse(today).minusDays(1).toString()

        // The run began yesterday: its marks stay there, which is what pinning is for.
        val state = FlowState(context)
        state.pinDay(yesterday)
        assertEquals("the run's own day", yesterday, state.today())

        PlayBudget.addFinishedEvent(context, account)

        assertEquals(
            "the count is on the day the event finished",
            1,
            PlayBudget.eventsFor(context, today, account)
        )
        assertEquals(
            "and not on the day the run began",
            0,
            PlayBudget.eventsFor(context, yesterday, account)
        )
    }
}
