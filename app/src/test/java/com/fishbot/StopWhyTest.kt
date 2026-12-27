package com.fishbot

import com.fishbot.record.StopWhy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every stop says what happened and what to do about it, and nothing else.
 *
 * The rule he set: one line, a cause and a next action, no step ids and no file names, and a stop the
 * app caused never benches the event. This walks every value of the enum, so a new stop cannot be
 * added without meeting the same bar.
 */
class StopWhyTest {

    @Test
    fun everyStopIsACauseAndANextActionInOneLine() {
        for (why in StopWhy.values()) {
            val line = why.line()
            assertTrue("${why.name} must say what happened", why.cause.isNotBlank())
            assertTrue("${why.name} must say what to do next", why.next.isNotBlank())
            assertTrue("${why.name} must be one line: cause — next", line.contains(" — "))
            assertFalse("${why.name} must not leak a step id", line.contains("step-"))
            assertFalse("${why.name} must not leak a file name", line.contains(".png") || line.contains(".jpg"))
            assertFalse("${why.name} must not leak a path", line.contains("/"))
        }
    }

    @Test
    fun anAppCausedStopNeverBlamesTheEvent() {
        assertFalse(StopWhy.ACCOUNT_UNCONFIRMED.blamesTheEvent)
        assertFalse(StopWhy.SERVICE_OFF.blamesTheEvent)
        assertFalse(StopWhy.RUN_TOO_LONG.blamesTheEvent)
        assertFalse(StopWhy.TAP_REFUSED.blamesTheEvent)
        assertFalse(StopWhy.APP_CAUSED.blamesTheEvent)
        // A step that never appeared is the event's problem, and the row is benched for it.
        assertTrue(StopWhy.STEP_TIMEOUT.blamesTheEvent)
        assertTrue(StopWhy.STEP_NOT_MATCHED.blamesTheEvent)
    }
}
