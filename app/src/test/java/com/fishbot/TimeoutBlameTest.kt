package com.fishbot

import com.fishbot.record.TimeoutBlame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * His phone renders about one frame a second, so the slow-gap test on its own is true on every look of
 * every run. Blaming the phone has to need the look count as well: a step that got its looks and did not
 * match is a picture that is not there, and the stop that sends him to the right step is the one to say.
 */
class TimeoutBlameTest {

    /** A second between frames: his phone, measured. */
    private val hisPhone = 1_000L

    @Test
    fun aStepThatGotItsLooksIsNotBlamedOnASlowPhone() {
        // Twenty looks over a grown budget, on a phone a second slow: the picture was not there.
        assertFalse(TimeoutBlame.phoneAtFault(20, hisPhone))
        // The look count decides on its own: exactly the minimum, on the same slow phone.
        assertFalse(TimeoutBlame.phoneAtFault(TimeoutBlame.MIN_LOOKS, hisPhone))
        // A fast phone with plenty of looks is not the phone either.
        assertFalse(TimeoutBlame.phoneAtFault(20, 16L))
    }

    @Test
    fun aBudgetThatExpiredAfterTwoLooksOnASlowPhoneStillSaysThePhone() {
        assertTrue(TimeoutBlame.phoneAtFault(2, hisPhone))
        assertTrue(TimeoutBlame.phoneAtFault(0, hisPhone))
        // One look short of the minimum is still short, at the boundary.
        assertTrue(TimeoutBlame.phoneAtFault(TimeoutBlame.MIN_LOOKS - 1, hisPhone))
    }

    @Test
    fun fewLooksOnAFastPhoneAreNotEnoughToBlameThePhone() {
        // The old test was an OR, so this case blamed the phone on the look count alone. The phone was
        // producing frames; a step that got two looks on a fast phone had a short budget, and the stop
        // that names the step is the one he can act on.
        assertFalse(TimeoutBlame.phoneAtFault(2, 16L))
        // No gap measured at all is not a slow phone: zero is not a measurement.
        assertFalse(TimeoutBlame.phoneAtFault(0, 0L))
    }

    @Test
    fun theSelectionCheckDecidesOnThreeLooksNotOnTheRate() {
        // The row-selection check waits for MIN_LOOKS frames before it judges, so on his phone (a frame a second)
        // the count it hands over is three. Three looks at a second is a decision: the row did not open, and the
        // sentence that says so is the one he can act on.
        assertFalse(TimeoutBlame.phoneAtFault(TimeoutBlame.MIN_LOOKS, 1_000L))
        // One look at the same rate is still the phone: there was no second look to compare against.
        assertTrue(TimeoutBlame.phoneAtFault(1, 1_000L))
        // And no frames at all is not the phone either - zero is not a measurement.
        assertFalse(TimeoutBlame.phoneAtFault(0, 0L))
    }

    @Test
    fun theSelectionCeilingLeavesRoomForTheLookItWaitsOn() {
        // Three looks at a second need three seconds; arming is not on a frame boundary, so the third look lands on
        // average half a gap later. A ceiling equal to the wait fired first and dropped the check in silence, which
        // is how «الحدث مش اتحدد» stayed unreachable.
        val ceiling = com.fishbot.record.selectionCeiling(1_000L)
        assertTrue("the ceiling must be past the look it waits for", ceiling > 3L * 1_000L)
        assertEquals(4_000L, ceiling)
        // And it is never below twice the settle, for a phone whose gaps are short enough that three of them are no
        // time at all.
        assertEquals(
            com.fishbot.record.MatchThreshold.EFFECT_SETTLE_MS * 2,
            com.fishbot.record.selectionCeiling(0L)
        )
        assertEquals(
            com.fishbot.record.MatchThreshold.EFFECT_SETTLE_MS * 2,
            com.fishbot.record.selectionCeiling(16L)
        )
    }

    @Test
    fun theCeilingIsTheOneThePressBudgetUses() {
        // The same ceiling caps the press budget, so the two cannot drift apart: a phone that is too slow
        // to be blamed for a step is also too slow to be given the full frame budget to press.
        assertFalse(TimeoutBlame.phoneAtFault(20, TimeoutBlame.SLOW_GAP_MS))
        assertTrue(TimeoutBlame.phoneAtFault(2, TimeoutBlame.SLOW_GAP_MS + 1))
    }
}
