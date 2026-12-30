package com.fishbot

import com.fishbot.safety.TapGate
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * The 700ms floor's bookkeeping is not a claim that a press went out.
 *
 * The floor has to be read before the press leaves - that is what a floor is - while "a gesture actually
 * went out" can only be known after the system answers. One field for both meant the floor stamped a press
 * for a gesture Android then refused, and the idle check read the silence after a refusal as "we pressed a
 * moment ago" instead of as an idle screen.
 */
class TapFloorStampTest {

    @Before
    fun arm() {
        TapGate.reset()
        // A live run with the gate open: the floor is between two presses of one run, and a
        // monitor-only gate answers MONITOR_ONLY before the floor is ever read.
        TapGate.runActive = true
        TapGate.monitorOnly = false
    }

    @Test
    fun aClearedPressDoesNotClaimAGestureWentOut() {
        assertEquals(TapGate.Refusal.NONE, TapGate.allowWhy(1_000L))
        assertEquals("nothing has left the app yet", 0L, TapGate.lastDispatchAt)
        assertEquals("the floor keeps its own stamp", 1_000L, TapGate.lastClearedAt)
    }

    @Test
    fun theFloorStillHoldsTheNextPressBack() {
        assertEquals(TapGate.Refusal.NONE, TapGate.allowWhy(1_000L))
        assertEquals(TapGate.Refusal.RATE_LIMIT, TapGate.allowWhy(1_200L))
        assertEquals(TapGate.Refusal.NONE, TapGate.allowWhy(1_800L))
    }

    @Test
    fun aStampFromAnotherClockIsNotTrusted() {
        TapGate.lastClearedAt = 9_000L
        assertEquals(TapGate.Refusal.NONE, TapGate.allowWhy(1_000L))
    }
}
