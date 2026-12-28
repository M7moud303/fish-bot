package com.fishbot

import com.fishbot.record.PressElsewhere
import com.fishbot.record.StopWhy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a press whose change landed outside the step's box means.
 *
 * Pure: no frame, no matcher, no Android. The branch that uses it needs a before-and-after pair and a
 * stubbed matcher, and a decision that ends a run must not be reachable only from code no test can stand
 * up.
 */
class PressElsewhereTest {

    @Test
    fun aPressThatRemovedTheControlLandedWhateverThePopupSays() {
        // The control is gone from the screen after the press: the press worked, and the change being
        // somewhere else is only where the game chose to show it.
        for (popup in listOf("yes", "no", "unknown")) {
            assertTrue(
                "gone with popup=$popup must be a landed press",
                PressElsewhere.of(gone = true, popup = popup) is PressElsewhere.Verdict.Landed
            )
        }
    }

    @Test
    fun aPressThatLeftTheControlInPlaceStopsWithTheSameReasonAsBefore() {
        assertEquals(
            StopWhy.POPUP_ABOVE,
            (PressElsewhere.of(gone = false, popup = "yes") as PressElsewhere.Verdict.Stop).why
        )
        assertEquals(
            StopWhy.PRESS_ELSEWHERE,
            (PressElsewhere.of(gone = false, popup = "no") as PressElsewhere.Verdict.Stop).why
        )
        // Unknown is the usual answer on this game, because the tree carries no words: it says the press
        // missed and the app could not see, instead of sending him to look for a window that may not exist.
        assertEquals(
            StopWhy.PRESS_ELSEWHERE_UNSEEN,
            (PressElsewhere.of(gone = false, popup = "unknown") as PressElsewhere.Verdict.Stop).why
        )
    }
}
