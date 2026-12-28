package com.fishbot

import com.fishbot.ui.HubLine
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The hub line says when the position was learned, and says nothing when it was never recorded.
 *
 * The section printed the window and the tab in the present tense beside an entry line that was already
 * past tense, so it showed a position as though it were still true. A row taught before the field existed
 * has no day, and its line must be exactly what it was before this existed.
 */
class HubLineTest {

    @Test
    fun aRowWithNoDaySaysExactlyWhatItSaidBefore() {
        assertEquals("أحداث — الأحداث", HubLine.where("أحداث", "الأحداث", 0L))
        assertEquals("أحداث — الأحداث", HubLine.where("أحداث", "الأحداث"))
        assertEquals("أحداث", HubLine.where("أحداث", "", 0L))
    }

    @Test
    fun aDatedRowCarriesTheDayItWasLearned() {
        // 6 February 2026, 12:00 in the phone's own timezone.
        val at = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.FEBRUARY, 6, 12, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals("أحداث — الأحداث · اتعلم 6 فبراير", HubLine.where("أحداث", "الأحداث", at))
    }

    /** The suffix itself, so the Arabic month names cannot drift. */
    @Test
    fun theSuffixIsOneShape() {
        val at = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 31, 9, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals("اتعلم 31 ديسمبر", HubLine.learned(at))
        assertEquals("", HubLine.learned(0L))
        assertEquals("", HubLine.learned(-5L))
    }
}
