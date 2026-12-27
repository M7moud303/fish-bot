package com.fishbot

import com.fishbot.capture.VisibilitySettle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bubble's visibility decision has to hold before the window follows it.
 *
 * He reported the bubble appearing and disappearing outside the game with nobody touching it. The
 * decision is read on a 400ms tick, so any input that flaps - a foreground package that alternates, a
 * capture session being restarted - used to add and remove the window 400ms apart. A wanted state now
 * has to hold for a second before it is acted on.
 */
class BubbleSettleTest {

    @Test
    fun aWantedStateThatFlipsNeverMovesTheWindow() {
        val settle = VisibilitySettle(settleMs = 1_000L)
        assertFalse("the first reading only primes it", settle.shouldAct(true, 0L))
        assertFalse("still inside the window", settle.shouldAct(true, 400L))
        assertFalse("it flipped back, so the window stays as it is", settle.shouldAct(false, 800L))
        assertFalse("and it flipped again", settle.shouldAct(true, 1_200L))
        assertFalse("a value that never holds is never acted on", settle.shouldAct(false, 1_600L))
    }

    @Test
    fun aStableChangeAppliesAfterTheSettlePeriod() {
        val settle = VisibilitySettle(settleMs = 1_000L)
        assertFalse("the first reading only primes it", settle.shouldAct(true, 0L))
        assertFalse("not yet a second", settle.shouldAct(true, 400L))
        assertFalse("still not a second", settle.shouldAct(true, 999L))
        assertTrue("a second of the same answer is a decision", settle.shouldAct(true, 1_000L))
        assertTrue("and it stays decided", settle.shouldAct(true, 1_400L))
    }

    @Test
    fun goingAwaySettlesTheSameWayAsComingBack() {
        val settle = VisibilitySettle(settleMs = 1_000L)
        assertFalse(settle.shouldAct(false, 0L))
        assertFalse(settle.shouldAct(false, 400L))
        assertTrue("hiding is a decision too, and it also waits", settle.shouldAct(false, 1_000L))
    }
}
