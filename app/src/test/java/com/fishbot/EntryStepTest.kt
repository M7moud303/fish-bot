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
        assertEquals(1, EventRows.entryIndexOf(listOf("", picture("p1"), picture("p2"))))
    }

    @Test
    fun aRowWhoseFirstStepHasAPictureKeepsZero() {
        val p1 = picture("p1")
        assertEquals(0, EventRows.entryIndexOf(listOf(p1, picture("p2"))))
    }

    /** A picture is a name and a file behind it now, so the fixtures are real files. */
    private fun picture(name: String): String =
        java.io.File.createTempFile("step-" + name, ".png").apply { deleteOnExit(); writeBytes(byteArrayOf(1)) }.absolutePath

    @Test
    fun theEntryOfADraftFirstRowIsNotOfferedASkipAndTheDraftIs() {
        // The page and the runner answer the same question: a dialog that offers «يعدّيها ويكمّل» on a step
        // the run refuses to skip is a control that cannot work.
        val draftFirst = listOf("", picture("p1"), picture("p2"))
        assertEquals("the entry at index 1 is never skipped", false, EventRows.skippableAt(draftFirst, 1))
        assertEquals("the draft that never plays may be", true, EventRows.skippableAt(draftFirst, 0))
        assertEquals("the last step is never skipped", false, EventRows.skippableAt(draftFirst, 2))
        val noDraft = listOf(picture("p1"), picture("p2"), picture("p3"))
        assertEquals(false, EventRows.skippableAt(noDraft, 0))
        assertEquals(true, EventRows.skippableAt(noDraft, 1))
        assertEquals(false, EventRows.skippableAt(noDraft, 2))
    }

    @Test
    fun aPathWithNoPictureAtAllFallsBackToTheFirstStep() {
        // Nothing to recognise the row by, and 0 is the answer every caller already had for that row.
        assertEquals(0, EventRows.entryIndexOf(listOf("", "", "")))
        assertEquals(0, EventRows.entryIndexOf(emptyList()))
    }
}
