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
    fun anotherAlefIsTheSameRow() {
        // Typed off a screenshot, the same word arrives with a bare alef, one with a hamza, one with a madda.
        assertTrue(RowNames.same("أحداث", "احداث"))
        assertTrue(RowNames.same("آلاف", "الاف"))
        assertTrue(RowNames.same("إعدادات", "اعدادات"))
    }

    @Test
    fun aTaMarbutaAndAHaAreTheSameRow() {
        assertTrue(RowNames.same("مرحلة", "مرحله"))
    }

    @Test
    fun aFinalYaAndAnAlefMaqsuraAreTheSameRow() {
        assertTrue(RowNames.same("مصطفى", "مصطفي"))
    }

    @Test
    fun aTatweelOrAHarakaIsNotPartOfTheName() {
        // The keyboard's own stretching and pointing, which he did not mean to type.
        assertTrue(RowNames.same("أحــداث", "أحداث"))
        assertTrue(RowNames.same("أَحْدَاث", "أحداث"))
        assertTrue(RowNames.same("أحداث\u200F", "أحداث"))
    }

    @Test
    fun theDigitsOfEitherKeyboardAreTheSameNumber() {
        assertTrue(RowNames.same("أحداث ٣", "أحداث 3"))
        assertTrue(RowNames.same("أحداث ۳", "أحداث 3"))
        assertTrue(RowNames.same("Event 1", "event 1"))
    }

    @Test
    fun differentWordsAreDifferentRows() {
        assertFalse(RowNames.same("أحداث الأسبوع", "أحداث اليوم"))
        assertFalse(RowNames.same("أحداث", "أحداث الأسبوع"))
    }
}
