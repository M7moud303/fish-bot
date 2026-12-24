package com.fishbot

import com.fishbot.record.FlowStep
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.record.withSharedPicture
import org.junit.Assert.assertEquals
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
}
