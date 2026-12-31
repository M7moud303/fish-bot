package com.fishbot

import com.fishbot.record.LedgerShare
import com.fishbot.store.EventRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the report says about his rows when it could not read them.
 *
 * The day file is the evidence he sends when something is wrong, and reading the rows is the one step in it that
 * can fail. It used to fail into an empty list, so the header said «rows 0 · done 0 · partial 0 · benched 0» and the
 * events section drew a heading with nothing under it: a report that says he has no rows when he has twelve, in the
 * one place the problem was meant to show. A failed read is not an empty account, and these tests hold the line
 * between the two.
 */
class LedgerRowsUnreadTest {

    @Test
    fun aFailedReadSaysSoAndCountsNothing() {
        val line = LedgerShare.rowsLine(null, done = 0, partial = 0, benched = 0, review = 0)

        assertEquals("rows — القراءة فشلت", line)
        // The cost: the file must not read as an account with nothing in it.
        assertFalse("a failed read is not «rows 0»", line.contains("rows 0"))
        assertFalse("and it carries no other counter", line.contains("done 0") || line.contains("benched 0"))
    }

    @Test
    fun theLedgerCountsStillPrintBesideAFailedRead() {
        // They are counted from the ledger file, not from the rows, so they are true either way - and a report that
        // dropped them would hide the lines that did make it.
        val line = LedgerShare.rowsLine(null, 0, 0, 0, 0, " · ledger lines 12 today · 3 earlier")

        assertEquals("rows — القراءة فشلت · ledger lines 12 today · 3 earlier", line)
    }

    @Test
    fun anAccountWithNoRowsStillSaysZero() {
        // The other half of the distinction: a read that worked and found nothing is a real zero, and it is printed.
        assertEquals(
            "rows 0 · done 0 · partial 0 · benched 0 · review 0",
            LedgerShare.rowsLine(emptyList(), 0, 0, 0, 0)
        )
    }

    @Test
    fun theCountersComeFromTheRowsThatWereRead() {
        val rows = listOf(EventRow("a", "أ"), EventRow("b", "ب"), EventRow("c", "ج"))
        val line = LedgerShare.rowsLine(rows, done = 2, partial = 1, benched = 1, review = 1, ledgerCounts = " · ledger lines 9 today")

        assertEquals("rows 3 · done 2 · partial 1 · benched 1 · review 1 · ledger lines 9 today", line)
        assertTrue("the failed sentence is not in a line that has numbers", !line.contains("فشلت"))
    }

    @Test
    fun aFailedBudgetReadSaysSoAndCarriesNoNumber() {
        // The line four above the events count. A zero here is a number he acts on, and it sat beside a count it
        // contradicted.
        val line = LedgerShare.playedLine(null, null)
        assertEquals("played today — القراءة فشلت", line)
        assertFalse("a failed read is not «0 min»", line.contains("0 min"))
        assertFalse("and not «0 credited»", line.contains("credited"))
    }

    @Test
    fun oneHalfOfTheBudgetFailingIsEnoughToSaySo() {
        // The two reads can fail apart, and half a day printed as a whole one is the same lie.
        assertEquals("played today — القراءة فشلت", LedgerShare.playedLine(42, null))
        assertEquals("played today — القراءة فشلت", LedgerShare.playedLine(null, 3))
    }

    @Test
    fun aDayThatHasNotPlayedStillPrintsZero() {
        // A read that worked and found nothing is a measurement, not a failure.
        assertEquals("played today 0 min · 0 credited", LedgerShare.playedLine(0, 0))
    }

    @Test
    fun aDayWithPlayInItPrintsItsNumbers() {
        assertEquals("played today 37 min · 4 credited (acc2)", LedgerShare.playedLine(37, 4, " (acc2)"))
    }
}
