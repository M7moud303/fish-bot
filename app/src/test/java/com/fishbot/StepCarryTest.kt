package com.fishbot

import com.fishbot.record.StepCarry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a re-teach keeps, and what it must not.
 *
 * The two writers kept their own lists and they drifted: the row's said four keys and the mode's said nine, so a
 * re-taught row lost «بتتكرر» and the wait a run had earned - the two the recording cannot state and the page and the
 * run are the only writers of. One list now, and this holds both halves of the rule: the settings travel, the
 * measurements of the picture that was just replaced do not.
 */
class StepCarryTest {

    @Test
    fun theSettingsAndTheLearningTravel() {
        val keys = StepCarry.KEYS.toSet()
        // The row's own three, minus `seen`, which was carried with them until it turned out to be a score
        // measured on the picture being replaced rather than a setting about the control.
        assertTrue(keys.containsAll(listOf("fallback", "record", "timeoutOverrideMs")))
        assertFalse("seen is the old picture's best score and decides fragile", keys.contains("seen"))
        // The four it did not, and could not get any other way.
        assertTrue(
            "the page's repeat answer and the run's earned wait are carried only here",
            keys.containsAll(listOf("repeatChosen", "waitMs", "waitBase", "effect", "effectDefault"))
        )
        // And the bar is not one of them: it was carried once, under the comment "the bar the step is judged by", and
        // every raise it held was measured on the picture being replaced. A fresh crop has never been looked for, so
        // the number it starts at is the one he taught - ThresholdPolicy.afterNewPicture, at both picture doors.
        assertFalse("the bar belongs to the picture, not to the step", keys.contains("threshold"))
    }

    @Test
    fun nothingMeasuredOnTheOldPictureIsCarried() {
        val carried = StepCarry.KEYS.toSet()
        for (key in StepCarry.measured) {
            assertTrue("$key is measured again from the new picture and must not be carried", !carried.contains(key))
        }
    }

    @Test
    fun oneListHasNoDuplicates() {
        // A duplicate would copy the same key twice and hide that one of the two sides stopped being written.
        assertEquals(StepCarry.KEYS.size, StepCarry.KEYS.toSet().size)
    }

    @Test
    fun historyFollowsTheControlAndMeasurementsFollowThePicture() {
        // The same button pressed the same way: its record survives a new picture.
        assertTrue(StepCarry.keepsHistory("abc:tap", "abc:tap"))
        // A different control: nothing to hang the old scores on.
        assertFalse(StepCarry.keepsHistory("abc:tap", "def:tap"))
        // No key minted at all, which is the candidate paths' case: no control, no history.
        assertFalse(StepCarry.keepsHistory("abc:tap", ""))
        assertFalse(StepCarry.keepsHistory("", ""))
    }
}
