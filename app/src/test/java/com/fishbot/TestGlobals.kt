package com.fishbot

import android.content.Context
import com.fishbot.capture.ForegroundApp
import com.fishbot.record.AutoRecord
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
    }
}
