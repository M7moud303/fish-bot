package com.fishbot

import com.fishbot.store.EventRow
import com.fishbot.store.EventRows
import com.fishbot.store.EventStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * A run that played and could not be confirmed survives the trip from the row file to the card.
 *
 * The flag was written on the run record and read by nothing: the card rebuilds its LastRun from the
 * row's own fields, so it read the default false and said «تمام» about the same run the home row called
 * «النهاية مش متأكدة». This test writes the run, reads the row back, and checks the flag is still there
 * and still reaches the card's verdict.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UnconfirmedRunTest {

    private val context get() = RuntimeEnvironment.getApplication()

    private val run = EventStore.LastRun(
        at = 1_800_000_000_000L,
        ms = 412_345L,
        done = 4,
        of = 4,
        tries = 9,
        first = 3,
        why = "",
        unconfirmed = true
    )

    @Test
    fun theRowCarriesTheFlagBack() {
        val id = "row-unconfirmed"
        EventRows.saveSteps(context, id, "حدث 1", "path", emptyList())
        EventStore.noteFailure(
            context, id, "المرحلة مش متأكدة إنها قفلت", 4, 4,
            lastRun = run, counts = false
        )
        val row: EventRow? = EventRows.get(context, id)
        assertTrue("the row must be there", row != null)
        assertTrue("the flag has to survive the row read", row!!.lastRunUnconfirmed)
        assertFalse("and it must not invent a stop reason", row.lastRunWhy.isNotBlank())
    }

    @Test
    fun aCleanRunDoesNotBorrowTheFlag() {
        val id = "row-clean"
        EventRows.saveSteps(context, id, "حدث 2", "path", emptyList())
        EventStore.noteSuccess(context, id, run.copy(unconfirmed = false))
        val row = EventRows.get(context, id)
        assertFalse(row!!.lastRunUnconfirmed)
    }
}
