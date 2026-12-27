package com.fishbot

import com.fishbot.capture.ForegroundApp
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

    fun reset() {
        TapGate.monitorOnly = true
        TapGate.runActive = false
        TapGate.stopReason = ""
        TapGate.reset()
        ForegroundApp.clearForTest()
    }
}
