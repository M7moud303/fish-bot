package com.fishbot

import com.fishbot.record.PressWalk
import com.fishbot.record.pressWalk
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The table behind the one case where a run goes back a step.
 *
 * A press the phone cancels leaves the run standing on a step the game never reached, and that step's
 * timeout is charged to a row that did nothing wrong. The run goes back only when every fact says the
 * advance is still this press's to undo - so each of the five inputs is varied here on its own, and
 * the four that are not STEP_BACK are the ones that keep an unwind from happening on a run that has
 * moved on.
 */
class PressWalkTest {

    private fun walk(
        answered: Boolean = true,
        cancelled: Boolean = true,
        advancedByThisPress: Boolean = true,
        nextStepMatched: Boolean = false,
        anotherPressSince: Boolean = false
    ) = pressWalk(answered, cancelled, advancedByThisPress, nextStepMatched, anotherPressSince)

    @Test
    fun `the one case that goes back`() {
        assertEquals(PressWalk.STEP_BACK, walk())
    }

    @Test
    fun `no answer yet holds the advance`() {
        assertEquals(PressWalk.HOLD, walk(answered = false))
        assertEquals("and a hold is a hold whatever else is true", PressWalk.HOLD, walk(answered = false, cancelled = false))
    }

    @Test
    fun `a press that landed keeps its advance`() {
        assertEquals(PressWalk.KEEP, walk(cancelled = false))
    }

    @Test
    fun `a press that advanced nothing is not unwound`() {
        assertEquals(
            "a repeat step presses without moving the run",
            PressWalk.KEEP,
            walk(advancedByThisPress = false)
        )
    }

    @Test
    fun `a step that appeared is proof the press landed`() {
        assertEquals(PressWalk.KEEP, walk(nextStepMatched = true))
    }

    @Test
    fun `a later press owns the run's place`() {
        assertEquals(PressWalk.KEEP, walk(anotherPressSince = true))
    }
}
