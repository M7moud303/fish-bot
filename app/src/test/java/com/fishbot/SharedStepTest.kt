package com.fishbot

import com.fishbot.record.FlowStep
import com.fishbot.record.MatchThreshold
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.record.withSharedPicture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A shared step lends its picture, never its meaning.
 *
 * Sharing exists so one library entry fixes every event that uses it. Taking the whole entry made
 * the library decide what the step does - and a row's last step, the one that says the stage
 * finished, became a tap whenever the library's copy of that picture was a tap. A stage that never
 * finishes stops the next one from starting.
 */
class SharedStepTest {

    private fun rowStep(action: StepAction) = FlowStep(
        id = "step-3",
        image = "/rows/own.png",
        action = action,
        timeoutMs = 8000L,
        fallback = StepFallback.STOP,
        repeat = true,
        threshold = 0.88,
        ref = "abc123",
        pressX = 640f,
        pressY = 470f
    )

    private fun libraryStep() = FlowStep(
        id = "abc123",
        image = "/library/shared.png",
        action = StepAction.TAP,
        timeoutMs = 20000L,
        fallback = StepFallback.RETRY,
        repeat = false,
        threshold = 0.80,
        ref = "abc123"
    )

    @Test
    fun theLibrarySuppliesThePicture() {
        val merged = rowStep(StepAction.TAP).withSharedPicture(libraryStep())
        assertEquals("/library/shared.png", merged.image)
        assertEquals(0.80, merged.threshold, 0.0001)
    }

    @Test
    fun theRowKeepsWhatTheStepDoes() {
        val merged = rowStep(StepAction.FINISHED).withSharedPicture(libraryStep())
        assertEquals(StepAction.FINISHED, merged.action)
        assertEquals(StepFallback.STOP, merged.fallback)
        assertEquals(true, merged.repeat)
    }

    @Test
    fun theRowKeepsWhereHePressed() {
        val merged = rowStep(StepAction.TAP).withSharedPicture(libraryStep())
        assertEquals(640f, merged.pressX, 0.0001f)
        assertEquals(470f, merged.pressY, 0.0001f)
    }

    @Test
    fun aTimeoutMayOnlyGetLonger() {
        // Never shorter: a shorter timeout than the row was taught with would fail a step that used
        // to pass.
        assertEquals(20000L, rowStep(StepAction.TAP).withSharedPicture(libraryStep()).timeoutMs)
        val slowRow = rowStep(StepAction.TAP).copy(timeoutMs = 60000L)
        assertEquals(60000L, slowRow.withSharedPicture(libraryStep()).timeoutMs)
    }

    @Test
    fun theRowKeepsItsOwnMask() {
        // A mask is what a step has when its button carries a count, a timer or a price. The library
        // has no mask of its own - LibraryStep has no such field - so the row's is the only one there
        // is, and the merge used to throw it away: `if (shared.image != null) shared.mask else mask`
        // was always true and always wrote null. The step then matched with the numbers in its
        // picture, timed out when they changed, and the row was benched for a picture that was fine.
        val row = rowStep(StepAction.TAP).copy(mask = "/rows/own.mask.png")
        assertEquals("/rows/own.mask.png", row.withSharedPicture(libraryStep()).mask)
    }

    @Test
    fun aLibraryMaskWouldWinIfTheLibraryHadOne() {
        // It does not today, and this is the line that would make it work if it ever did: the picture
        // is the library's, so a mask cut for that picture belongs with it.
        val row = rowStep(StepAction.TAP).copy(mask = "/rows/own.mask.png")
        val shared = libraryStep().copy(mask = "/library/theirs.mask.png")
        assertEquals("/library/theirs.mask.png", row.withSharedPicture(shared).mask)
    }

    @Test
    fun theReadingsComeWithThePicture() {
        // A row taught on something still, whose shared picture was replaced by a crop that moves. The repair
        // writes -1/-1 and not fragile on the entry; the borrowing step has to read those, or it presses on the
        // first match with no agreeing shot - the one state the verdict carries that the share cannot.
        val moved = libraryStep().copy(stable = -1f, stableNear = -1f, fragile = false)
        val merged = rowStep(StepAction.TAP)
            .copy(stable = 0.9f, stableNear = 0.9f, fragile = true)
            .withSharedPicture(moved)

        assertEquals(-1f, merged.stable, 0f)
        assertEquals(-1f, merged.stableNear, 0f)
        assertEquals(false, merged.fragile)
        // What the runner reads: nothing was measured, so nothing is fragile - no settle on the press, no «هش».
        assertFalse(MatchThreshold.storedFragile(merged.stable, merged.stableNear, merged.fragile))
    }

    @Test
    fun aFragileEntryMakesTheBorrowingStepFragile() {
        // The other direction: the entry's own numbers say the control moved, and the row has to press with the
        // agreeing shot rather than on the first match.
        val judged = libraryStep().copy(stable = 0.9f, stableNear = 0.2f, fragile = true)
        val merged = rowStep(StepAction.TAP).withSharedPicture(judged)

        assertTrue(MatchThreshold.storedFragile(merged.stable, merged.stableNear, merged.fragile))
    }
}
