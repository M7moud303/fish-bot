package com.fishbot

import com.fishbot.store.EventRows
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * One answer for how long a step gets to appear.
 *
 * The events-review save wrote a flat 15000 and the row path wrote waitedMs + 8000, so two rows taught the same way
 * behaved differently depending on which button he used.
 */
class StepTimeoutTest {

    @Test
    fun `no wait still gets the floor`() {
        assertEquals(8_000L, EventRows.timeoutFor(0))
    }

    @Test
    fun `a twelve second wait gets twenty`() {
        assertEquals(20_000L, EventRows.timeoutFor(12_000))
    }

    @Test
    fun `a long wait is capped`() {
        assertEquals(60_000L, EventRows.timeoutFor(90_000))
    }
}
