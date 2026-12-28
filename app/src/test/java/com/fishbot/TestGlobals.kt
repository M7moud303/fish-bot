package com.fishbot

import android.content.Context
import com.fishbot.capture.ForegroundApp
import com.fishbot.record.AutoRecord
import com.fishbot.safety.AppOverlay
import com.fishbot.safety.TapGate

/**
 * The starting state every fixture shares.
 *
 * The gate and the foreground report are statics. A class that sets one and does not clear it leaves
 * it for whichever class runs next, so the suite's result depended on class order - SafetyTest passed
 * alone and failed after FragileStepTest. This is the one line that makes the starting state the same
 * on every run. It changes no assertion: it is the state a phone is in before a run starts.
 */
object TestGlobals {

    /**
     * The game package is a static too, and it was the one left out of the first version of this:
     * a class that set it and did not clear it made the next class's run abort at the foreign-screen
     * gate, because a foreground report of one game against another game's stored package is not the
     * game in front. Same rule as the rest: the starting state is the phone's, not the last test's.
     */
    fun reset(context: Context) {
        reset()
        AutoRecord.setGamePackage(context, "")
    }

    fun reset() {
        TapGate.monitorOnly = true
        TapGate.runActive = false
        TapGate.stopReason = ""
        TapGate.reset()
        ForegroundApp.clearForTest()
        // And the app's own windows, for the same reason: a class that published a bubble or a panel
        // left it published, and the tap then refused every press in the next class as "over the
        // bubble" - a failure that looked like the tap's fault and was the suite's.
        AppOverlay.publish(null, null, false)
    }

    /**
     * The ledger write the app itself does, for a fixture that asserts a ledger line.
     *
     * The runner does not write the ledger: reportAttempt hands the line to onAttempt, and the app wires
     * that in CaptureService. A fixture that leaves onAttempt null and then asserts "the wait is written
     * as a wait" is asserting a line nothing can have written - which is how five tests came to be green
     * over a path that could not reach them, and how four more came to be red for a reason that was the
     * fixture's. This is that wiring, in one place, so a fixture cannot forget it again.
     */
    fun ledgerOnAttempt(
        context: Context
    ): (String, String, Int, com.fishbot.record.Match?, Double, Long, String, Int, String, Double) -> Unit =
        { eventId, stepId, attempt, match, threshold, waitedMs, outcome, frames, how, colour ->
            com.fishbot.record.RunLedger.append(
                context,
                com.fishbot.record.RunLedger.line(
                    System.currentTimeMillis(), eventId, stepId, attempt,
                    match, threshold, waitedMs, outcome, frames, how, colour = colour
                )
            )
        }
}
