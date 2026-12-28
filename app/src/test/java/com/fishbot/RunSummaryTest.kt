package com.fishbot

import androidx.test.core.app.ApplicationProvider

import com.fishbot.record.RunSummary
import com.fishbot.safety.TapGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The loop's last line counts what the app did, and never invents what it did not see.
 *
 * Three facts: entries, minutes, tickets the guard refused. A number the caller cannot supply is left out of
 * the line, because a missing measurement and a measured zero are different facts - and nothing here counts
 * what the game dropped, which the app cannot read.
 */
class RunSummaryTest {

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        TapGate.resetTicketCount()
        TapGate.lastTapRefusal = ""
    }

    @Test
    fun theThreeFactsAreOneLine() {
        assertEquals("٣ أحداث · ١٤ دقيقة · صفر تذاكر", RunSummary.line(3, 14 * 60_000L, 0))
    }

    @Test
    fun oneAndTwoGetTheirOwnWords() {
        assertEquals("حدث · دقيقة · تذكرة", RunSummary.line(1, 60_000L, 1))
        assertEquals("حدثين · دقيقتين · تذكرتين", RunSummary.line(2, 2 * 60_000L, 2))
        assertEquals("١١ حدث · ٣٠ دقيقة · ٥ تذاكر", RunSummary.line(11, 30 * 60_000L, 5))
    }

    @Test
    fun aNumberNobodyCountedIsLeftOutRatherThanWrittenAsZero() {
        assertEquals("٣ أحداث · ١٤ دقيقة", RunSummary.line(3, 14 * 60_000L, null))
        assertEquals("٣ أحداث · صفر تذاكر", RunSummary.line(3, -1L, 0))
        assertFalse(RunSummary.line(3, -1L, null).contains("صفر"))
    }

    @Test
    fun theGuardCountsItsOwnRefusalsAndNothingElse() {
        TapGate.lastTapRefusal = "foreground"
        assertEquals(0, TapGate.ticketRefusals)
        TapGate.lastTapRefusal = "ticket"
        TapGate.lastTapRefusal = "ticket"
        assertEquals(2, TapGate.ticketRefusals)
        assertTrue(TapGate.refusedForTicket())
        TapGate.resetTicketCount()
        assertEquals(0, TapGate.ticketRefusals)
    }
}
