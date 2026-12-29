package com.fishbot

import com.fishbot.record.StopWhy
import com.fishbot.record.deadTapStop
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A press that changed nothing, and who gets blamed for it.
 *
 * The branch counted every no-change frame as a dead tap and aborted after two, blaming the event - so two of
 * them benched a row. A phone whose frames arrive slower than the slow-device line had no chance to answer, and
 * the timeout branch already refuses to blame the event for that; this is the same reading on the same fact.
 */
class DeadTapStopTest {

    @Test
    fun `a slow phone is not the event's fault`() {
        assertEquals(StopWhy.SLOW_DEVICE, deadTapStop(repeatStep = true, slowPhone = true))
        assertEquals(StopWhy.SLOW_DEVICE, deadTapStop(repeatStep = false, slowPhone = true))
    }

    @Test
    fun `a repeat step that never moves is the sweep running out`() {
        assertEquals(StopWhy.SCREEN_STILL, deadTapStop(repeatStep = true, slowPhone = false))
    }

    @Test
    fun `a one-shot step that never answers is a screen that never answered`() {
        assertEquals(StopWhy.SCREEN_NEVER_ANSWERED, deadTapStop(repeatStep = false, slowPhone = false))
    }
}
