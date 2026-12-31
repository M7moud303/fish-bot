package com.fishbot

import com.fishbot.record.AdaptiveThreshold
import com.fishbot.record.StepCarry
import com.fishbot.store.EventRows
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a step keeps when it is given a new picture of the same control.
 *
 * The history belongs to the button he presses, so the attempts and the hits cross over. The scores and the best
 * score were measured on the crop that no longer exists, and the scores are the only thing that lowers a bar - so a
 * record carried whole handed the new picture a bar the old one earned, and the step ran at a number nothing had
 * measured on the picture it now shows.
 */
class StepCarryRecordTest {

    /** A record in the words the store writes it: [EventRows.recordJson] is the only writer of this shape. */
    private fun record(scores: List<Double>) = JSONObject()
        .put("attempts", 9)
        .put("hits", 7)
        .put("firstTry", 4)
        .put("fails", 2)
        .put("best", 0.91)
        .put("scores", JSONArray().also { array -> scores.forEach { array.put(it) } })

    /** A step as the store writes it: the record lives under its own key. */
    private fun step(scores: List<Double>) = JSONObject().put("record", record(scores))

    @Test
    fun theControlsHistoryCrossesAndTheOldPicturesScoresDoNot() {
        val fresh = StepCarry.recordForNewPicture(record(listOf(0.81, 0.82, 0.81, 0.82, 0.81)))

        // Read the way the app reads it: through EventRows.recordFrom, not off the JSON by the key this test
        // happens to have written. A copy that clears "bestScore" while the reader reads "best" passes every
        // assertion made on the JSON and still hands the new picture the old crop's best.
        val read = EventRows.recordFrom(JSONObject().put("record", fresh))!!
        assertEquals("the control's attempts stay", 9, read.attempts)
        assertEquals("its hits stay", 7, read.hits)
        assertEquals("its first-try hits stay", 4, read.firstTryHits)
        assertEquals("its failures stay", 2, read.fails)
        assertEquals("the old picture's scores go", 0, read.scores.size)
        assertEquals("and its best score with them", -1.0, read.bestScore, 0.0)
    }

    @Test
    fun theRecordItCameFromIsNotTouched() {
        // A copy, not the argument: the carry paths put the same instance into the new step, so mutating it here
        // would clear the record of the step it was carried from.
        val old = record(listOf(0.81, 0.82, 0.81, 0.82, 0.81))
        StepCarry.recordForNewPicture(old)
        val read = EventRows.recordFrom(JSONObject().put("record", old))!!
        assertEquals("the old picture's scores survive on the step it came from", 5, read.scores.size)
        assertEquals(0.91, read.bestScore, 0.0)
    }

    @Test
    fun theNewPictureStartsAtTheTaughtBarAndNotTheOldOnes() {
        val taught = 0.86
        val carried = step(listOf(0.81, 0.82, 0.81, 0.82, 0.81))
        // What the record proposed before this rule: a bar the old crop earned.
        assertTrue(
            "the old scores really did lower the bar",
            AdaptiveThreshold.effective(taught, EventRows.recordFrom(carried)) < taught
        )
        carried.put("record", StepCarry.recordForNewPicture(carried.getJSONObject("record")))
        assertEquals(
            "and the new picture starts where it was taught",
            taught,
            AdaptiveThreshold.effective(taught, EventRows.recordFrom(carried)),
            0.0
        )
        // The history the card shows is untouched by the change.
        assertEquals(9, carried.getJSONObject("record").getInt("attempts"))
        assertFalse(carried.getJSONObject("record").has("scores") && carried.getJSONObject("record").getJSONArray("scores").length() > 0)
    }
}
