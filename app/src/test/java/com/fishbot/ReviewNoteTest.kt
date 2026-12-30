package com.fishbot

import com.fishbot.record.LedgerShare
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * The report dates «محل نظر» the way the row's own card already did.
 *
 * The note stays until a run succeeds, so without a date a stop from three days ago read as the last thing that
 * happened. A row written before the key existed carries NOT_KNOWN, and then nothing is printed at all.
 */
class ReviewNoteTest {

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun aReasonWithNoDateKeepsExactlyTheWordsItHad() {
        assertEquals(" · محل نظر: الشاشة اتغيرت", LedgerShare.reviewNote("الشاشة اتغيرت", 0L, 1_000L))
        assertEquals(" · محل نظر: الشاشة اتغيرت", LedgerShare.reviewNote("الشاشة اتغيرت", -1L, 1_000L))
    }

    @Test
    fun aReasonFromTodayIsDatedWithItsTime() {
        val now = at(2026, Calendar.DECEMBER, 31, 0, 20)
        val when_ = at(2026, Calendar.DECEMBER, 31, 0, 5)
        val line = LedgerShare.reviewNote("الشاشة اتغيرت", when_, now)
        assertTrue(line, line.contains("00:05"))
        // Today's stamp carries no date: the report is about today, and a date on every line is noise.
        assertFalse(line, line.contains("/"))
    }

    @Test
    fun anOlderReasonCarriesItsDate() {
        val now = at(2026, Calendar.DECEMBER, 31, 0, 20)
        val when_ = at(2026, Calendar.DECEMBER, 28, 22, 41)
        val line = LedgerShare.reviewNote("الشاشة اتغيرت", when_, now)
        assertTrue(line, line.contains("22:41"))
        assertTrue(line, line.contains("28/12"))
    }

    @Test
    fun noReasonPrintsNothingAtAll() {
        assertEquals("", LedgerShare.reviewNote("", 5_000L, 9_000L))
    }
}
