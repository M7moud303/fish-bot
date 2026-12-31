package com.fishbot

import com.fishbot.store.EventRow
import com.fishbot.ui.RowsStamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The events page rebuilds when something it draws moved, and not otherwise.
 *
 * The bench is the case that was missed: it is written into EventStore's stats, no `updatedAt` moves with it, and the
 * list draws it three ways - so a run that benched a row left the page showing it as playable, with a tick box that
 * played nothing because the queue drops benched rows.
 */
class RowsStampTest {

    private fun row(id: String, updatedAt: Long = 1_700_000_000_000L, benched: Boolean = false) =
        EventRow(id = id, name = id, updatedAt = updatedAt, benched = benched)

    @Test
    fun aBenchMovesTheStampBothWays() {
        val playable = listOf(row("a"), row("b"))
        val benched = listOf(row("a"), row("b", benched = true))
        assertNotEquals(RowsStamp.of(playable), RowsStamp.of(benched))
        // And approving it again puts the page back where it was, so the return rebuilds once more.
        assertNotEquals(RowsStamp.of(benched), RowsStamp.of(playable))
        assertEquals(RowsStamp.of(playable), RowsStamp.of(playable))
    }

    @Test
    fun oneBenchedAndOneApprovedIsNotTheSameSet() {
        // A count would call these equal and leave the list stale.
        val first = listOf(row("a", benched = true), row("b"))
        val second = listOf(row("a"), row("b", benched = true))
        assertNotEquals(RowsStamp.of(first), RowsStamp.of(second))
    }

    @Test
    fun aPlainReturnKeepsTheScroll() {
        val rows = listOf(row("a"), row("b"))
        assertEquals(RowsStamp.of(rows), RowsStamp.of(rows))
        // And an edit still moves it, which is what the stamp was for before the bench.
        assertNotEquals(RowsStamp.of(rows), RowsStamp.of(listOf(row("a", updatedAt = 1_700_000_001_000L), row("b"))))
    }
}
