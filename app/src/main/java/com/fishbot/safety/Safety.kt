package com.fishbot.safety

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.store.*
import com.fishbot.ui.*

/**
 * The one gate every dispatched touch passes through, and the one place that knows whether a run is
 * live. Nothing in the app calls dispatchGesture without passing here first, so a mistake upstream
 * cannot turn into a finger on his screen.
 *
 * Defaults are the safe side: monitor only, no run, nothing leaves the app.
 */
object TapGate {

    /** Monitor mode refuses every touch, whatever the runner thinks it is doing. */
    @Volatile
    var monitorOnly: Boolean = true

    /** True only while a run is live. Cleared by every stop path, never restored by itself. */
    @Volatile
    var runActive: Boolean = false

    /** Why the last run stopped, for the status line and the log. */
    @Volatile
    var stopReason: String = ""

    /** Last time a gesture was actually dispatched; also how a real finger is told apart. */
    @Volatile
    var lastDispatchAt: Long = 0L

    @Volatile
    var dispatched: Int = 0
        private set

    @Volatile
    var refusedInMonitor: Int = 0
        private set

    /** Two touches never leave closer together than this, so no loop can hammer the screen. */
    const val MIN_GAP_MS = 700L

    /** A step that is explicitly a repeat may press again sooner, and only such a step may. */
    const val REPEAT_GAP_MS = 250L

    fun allow(now: Long, repeatStep: Boolean = false): Boolean {
        if (monitorOnly) {
            refusedInMonitor++
            return false
        }
        if (!runActive) return false
        val gap = if (repeatStep) REPEAT_GAP_MS else MIN_GAP_MS
        if (now - lastDispatchAt < gap) return false
        lastDispatchAt = now
        dispatched++
        return true
    }

    /** Stops everything that could touch the screen. Called by every stop path. */
    fun close(reason: String) {
        stopReason = reason
        runActive = false
    }
}
