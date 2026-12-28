package com.fishbot

import com.fishbot.ui.RowNames
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A name typed twice off a screenshot is one row, not two.
 */
class RowNamesTest {

    @Test
    fun theSameWordsAreTheSameRow() {
        assertTrue(RowNames.same("أحداث الأسبوع", "أحداث الأسبوع"))
    }

    @Test
    fun aSecondTypingAddsSpacesAndNothingElse() {
        assertTrue(RowNames.same("أحداث  الأسبوع ", " أحداث الأسبوع"))
    }

    @Test
    fun differentWordsAreDifferentRows() {
        assertFalse(RowNames.same("أحداث الأسبوع", "أحداث اليوم"))
        assertFalse(RowNames.same("أحداث", "أحداث الأسبوع"))
    }
}
