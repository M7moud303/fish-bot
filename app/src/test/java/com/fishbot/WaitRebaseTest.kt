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
    fun aStepWithNoStoredTimeoutIsRebasedAgainstTheReadersDefault() {
        // A mode step written without timeoutMs has no taught number in the file, and both readers of that file
        // substitute 15000 for the missing key (EventRows.timeoutInForce). Rebased against a raw zero the ceiling
        // collapses onto the pause itself, 1.5 x 0 + waited, and a learned 21000 with a 6000 pause came out at the
        // pause alone: zero search, a step that fails every time, and marked so no later pass would look again.
        assertEquals(
            27_000L,
            WaitRebase.rebased(21_000L, 6_000, com.fishbot.store.EventRows.timeoutInForce(0L, 15_000L))
        )
        // And the size of what the raw zero did, so the line above is a real difference and not a rounding.
        assertTrue(
            "a zero taught number collapses the window onto the pause",
            WaitRebase.rebased(21_000L, 6_000, com.fishbot.store.EventRows.timeoutInForce(0L, 0L)) < 10_000L
        )
    }

    @Test
    fun aLearnedWaitIsNotRebasedAgain() {
        // The learner writes from the tap base by construction - learn() caps with ceilingOf(taught, waited) - so its
        // number carries the marker and the pass leaves it alone: 15000 on a 14s step with a 6s pause stays 15 seconds
        // of search, where a rebase would have made it 21000 and the search would have dropped to 9.
        assertFalse(WaitRebase.needsRebase(WaitRebase.MARK, 15_000L, 6_000))
        // What the pass would have done to that number, so the line above is about a real change and not a no-op.
        assertEquals(21_000L, WaitRebase.rebased(15_000L, 6_000, 14_000L))
    }

    @Test
    fun everyWaitTheAppWritesCarriesItsBase() {
        // A number written from the tap base without the marker reads as one from before the base moved, and the next
        // pass adds the pause to it a second time. The learner and this pass are the two writers, and both say which
        // base they wrote; a third one that does not would re-open the same hole, so the call sites are the guard.
        val sources = listOf(
            "src/main/java/com/fishbot/record/AutoRecord.kt",
            "src/main/java/com/fishbot/store/WaitRebase.kt"
        )
        for (path in sources) {
            val text = java.io.File(path).readText()
            var at = text.indexOf("setStepWait(")
            var seen = 0
            while (at >= 0) {
                seen++
                val call = text.substring(at, minOf(text.length, at + 200))
                assertTrue("$path writes a wait without its base: ${call.take(120)}", call.contains("tapBase = true"))
                at = text.indexOf("setStepWait(", at + 1)
            }
            assertTrue("$path is expected to write a wait", seen > 0)
        }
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
