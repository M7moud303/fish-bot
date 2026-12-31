package com.fishbot

import com.fishbot.record.StopWhy
import com.fishbot.record.stopForRefusal
import com.fishbot.safety.TapGate
import com.fishbot.safety.TapRule
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The sentence a refused press stops the run with, pinned branch by branch.
 *
 * This table decides every refusal sentence in the app, and until now nothing guarded it: it was a
 * nine-branch if/else inside the runner, reachable only from a method that needs a Context, a Flow
 * and a frame. Each case below is one branch of that chain, in the same order, with the same words -
 * so a change to any of them, or a reordering that lets one word answer for another, fails here
 * instead of on his phone.
 *
 * The order matters and is tested: a word that reaches the chain always answers before the
 * foreground word does, which is why the foreground case is the last thing asked.
 */
class RefusalStopTest {

    private fun stop(refusedFor: String, lastTapRefusal: String = "") =
        stopForRefusal(refusedFor, lastTapRefusal)

    @Test
    fun aPurchaseConfirmIsNotTheTicketButton() {
        assertEquals(StopWhy.PURCHASE, stop(TapGate.PURCHASE))
    }

    @Test
    fun theTicketButtonHasItsOwnSentence() {
        assertEquals(StopWhy.TICKETS, stop(TapGate.TICKET))
        // The same word arrives from the verdict, and must land in the same place.
        assertEquals(StopWhy.TICKETS, stop(TapRule.Verdict.NOT_CLEARED.refusal))
    }

    @Test
    fun theAutopilotSwitchIsNotTheButton() {
        assertEquals(StopWhy.AUTOPILOT_OFF, stop(TapGate.AUTOPILOT))
    }

    @Test
    fun theBubbleAndThePanelAreNamed() {
        assertEquals(StopWhy.BUBBLE_OVER, stop(TapRule.Verdict.BUBBLE.refusal))
        assertEquals(StopWhy.PANEL_OVER, stop(TapRule.Verdict.PANEL.refusal))
    }

    @Test
    fun aGestureAndroidWouldNotTakeIsNotTheAppsRefusal() {
        assertEquals(StopWhy.DISPATCH_REFUSED, stop(TapGate.NOT_TAKEN))
    }

    @Test
    fun everyOtherWordIsTheGenericRefusal() {
        assertEquals(StopWhy.TAP_REFUSED, stop(TapRule.Verdict.MONITOR_ONLY.refusal))
        assertEquals(StopWhy.TAP_REFUSED, stop(TapRule.Verdict.NOT_ARMED.refusal))
        assertEquals("a word the app has never heard of", StopWhy.TAP_REFUSED, stop("something-else"))
    }

    @Test
    fun theGameNotInFrontIsTheWorld() {
        // The one refusal whose word the runner never sees: refusedFor() answers empty for it. Set,
        // not assumed - the field is process-wide and another test class may have left a word in it.
        TapGate.lastTapRefusal = TapGate.FOREGROUND
        assertEquals("", TapGate.refusedFor())
        assertEquals(StopWhy.WORLD_GONE, stop(TapGate.refusedFor(), TapGate.lastTapRefusal))
        TapGate.lastTapRefusal = ""
    }

    @Test
    fun nothingRefusedAtAllIsStillARefusal() {
        assertEquals(StopWhy.TAP_REFUSED, stop("", ""))
    }

    @Test
    fun aWordAnswersBeforeTheForegroundDoes() {
        assertEquals(
            "a press with a word of its own is not explained by where he was standing",
            StopWhy.TAP_REFUSED,
            stop(TapRule.Verdict.MONITOR_ONLY.refusal, TapGate.FOREGROUND)
        )
    }
}
