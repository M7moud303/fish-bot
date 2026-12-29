package com.fishbot

import com.fishbot.record.resumeIndex
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * When a run may pick an event up in the middle.
 *
 * The day file keeps the step an interrupted run stopped on, and it cannot tell a game still sitting on that
 * stage from a game he went back to the hub on. Reading it blind resumed on the hub, looked for a step that was
 * not there, spent the budget and wrote a failure on a row whose path was fine - and two of those stop the run.
 */
class ResumeIndexTest {

    @Test
    fun `the step is resumed when its picture is on the screen`() {
        assertEquals(3, resumeIndex(3, pictureHere = true))
    }

    @Test
    fun `a pointer with no picture behind it starts the event at zero`() {
        assertEquals(0, resumeIndex(3, pictureHere = false))
    }

    @Test
    fun `no pointer is a fresh event`() {
        assertEquals(0, resumeIndex(null, pictureHere = true))
    }

    @Test
    fun `the first step is the same as starting`() {
        assertEquals(0, resumeIndex(0, pictureHere = true))
    }
}
