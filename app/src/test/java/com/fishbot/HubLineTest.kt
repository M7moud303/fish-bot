package com.fishbot

import com.fishbot.ui.HubLine
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The hub block says where the row lives, and a partial block says only what it knows.
 */
class HubLineTest {

    @Test
    fun theWindowAndItsTabAreOneLine() {
        assertEquals("نافذة الأحداث — أحداث", HubLine.where("نافذة الأحداث", "أحداث"))
    }

    @Test
    fun aHalfLearnedBlockStillSaysItsHalf() {
        assertEquals("نافذة الأحداث", HubLine.where("نافذة الأحداث", ""))
        assertEquals("أحداث", HubLine.where("", "أحداث"))
        assertEquals("", HubLine.where("", ""))
    }

    @Test
    fun theEntryNamesTheDotWhenThereWasOne() {
        assertEquals("الصف: ٥ صفوف · النقطة عليه", HubLine.row("٥ صفوف", true))
        assertEquals("الصف: ٥ صفوف", HubLine.row("٥ صفوف", false))
    }

    @Test
    fun anUnknownEntrySaysNothingRatherThanAnEmptyLabel() {
        assertEquals("", HubLine.row("", true))
        assertEquals("", HubLine.row("   ", false))
    }
}
