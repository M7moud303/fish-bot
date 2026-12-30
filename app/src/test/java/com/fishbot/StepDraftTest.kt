package com.fishbot

import com.fishbot.record.StepNote
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which steps are counted as having no picture.
 *
 * The two cards split the row's steps on this, and the split decides what he is told to do: a step with no
 * picture needs a teach, and a step whose picture moves needs a tighter crop. They used to split on
 * stable <= 0, which counts a measured-and-moving crop as having no picture.
 */
class StepDraftTest {

    @Test
    fun aStepWrittenWithDraftHasNoPicture() {
        val o = JSONObject().put("id", "s1").put("draft", true).put("image", "")
        assertTrue(StepNote.draftOf(o))
    }

    @Test
    fun anOlderStepWithNoImagePathHasNoPicture() {
        // Files from before the key existed: the empty image path is the same claim in the older shape.
        val o = JSONObject().put("id", "s1").put("image", "")
        assertTrue(StepNote.draftOf(o))
    }

    @Test
    fun aPictureThatMovesIsNotAStepWithNoPicture() {
        // stable = 0 here means measured and entirely moving - a spinning control, a counter - and its
        // repair is a tighter crop, not a re-teach.
        val o = JSONObject().put("id", "s1").put("image", "steps/s1.png").put("stable", 0.0)
        assertFalse(StepNote.draftOf(o))
        val note = StepNote(id = "s1", note = "", fragile = true, stable = 0f, draft = StepNote.draftOf(o))
        assertTrue("measured and moving is fragile", note.fragile)
        assertFalse("and it is not a step with no picture", note.draft)
        assertEquals(0f, note.stable)
    }
}
