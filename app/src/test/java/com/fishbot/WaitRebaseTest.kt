package com.fishbot

import com.fishbot.store.WaitRebase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The waits learned on the old ledger base, moved onto the one the run measures on now.
 *
 * `waited=` used to be the step's own clock - search time, pause excluded - so a stored waitMs was a search time. It
 * is now measured from the tap, and a stored number is applied from the tap, so a step with a recorded pause would
 * have lost exactly that much search: a learned 21s with a 6s pause gives 15. The pass adds the pause back, once.
 */
class WaitRebaseTest {

    @Test
    fun aLearnedWaitGainsThePauseItWasLearnedWithout() {
        // Taught 14000 (the teach stores the pause plus eight), a 6s pause, a learned 21s: 21 seconds of search
        // before, and the same after the pass.
        assertEquals(27_000L, WaitRebase.rebased(waitMs = 21_000L, waitedMs = 6_000, taughtMs = 14_000L))
        // The cap is the pause-aware one, so a number at the old ceiling is still inside the new window.
        assertEquals(27_000L, WaitRebase.rebased(waitMs = 40_000L, waitedMs = 6_000, taughtMs = 14_000L))
        // A step with no pause is already on the right base and is not touched.
        assertEquals(21_000L, WaitRebase.rebased(waitMs = 21_000L, waitedMs = 0, taughtMs = 14_000L))
        // A step with no learned wait has nothing to rebase.
        assertEquals(0L, WaitRebase.rebased(waitMs = 0L, waitedMs = 6_000, taughtMs = 14_000L))
    }

    @Test
    fun aStepThePassWroteIsNotWalkedAgain() {
        // The numbers it writes are indistinguishable from numbers learned on the new base, so a second pass would add
        // the pause twice. The marker on the row is the guard, and this is the answer the guard gives - so a walk
        // interrupted after one row, a second account and a restored backup each get the pass exactly once.
        assertTrue(WaitRebase.needsRebase(waitBase = "", waitMs = 21_000L, waitedMs = 6_000))
        assertFalse(
            "a row this pass already wrote must not be rebased again",
            WaitRebase.needsRebase(waitBase = WaitRebase.MARK, waitMs = 21_000L, waitedMs = 6_000)
        )
        // A marker on a step with nothing to rebase changes nothing either way.
        assertFalse(WaitRebase.needsRebase(waitBase = "", waitMs = 0L, waitedMs = 6_000))
        assertFalse(WaitRebase.needsRebase(waitBase = "", waitMs = 21_000L, waitedMs = 0))
    }
}
