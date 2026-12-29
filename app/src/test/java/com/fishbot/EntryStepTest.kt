package com.fishbot

import com.fishbot.store.EventRows
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The entry is the first step with a picture, and the two readers that decide what a row may lose ask it
 * the same way.
 *
 * A press that came before the first frame is kept as a step with no picture, so on that row index 0 is the
 * empty draft and the entry is the picture at index 1. Reading "the entry" as index 0 let him drop the
 * picture the row is recognised by, and answered "not available" about a row whose entry is right there.
 *
 * The rule is one function over the images of a path, so it is checked here without a row on disk.
 */
class EntryStepTest {

    @Test
    fun aBlankDraftAtTheStartPutsTheEntryAtOne() {
        assertEquals(1, EventRows.entryIndexOf(listOf("", "p1", "p2")))
    }

    @Test
    fun aRowWhoseFirstStepHasAPictureKeepsZero() {
        assertEquals(0, EventRows.entryIndexOf(listOf("p1", "p2")))
    }

    @Test
    fun aPathWithNoPictureAtAllFallsBackToTheFirstStep() {
        // Nothing to recognise the row by, and 0 is the answer every caller already had for that row.
        assertEquals(0, EventRows.entryIndexOf(listOf("", "", "")))
        assertEquals(0, EventRows.entryIndexOf(emptyList()))
    }
}
