package com.fishbot.safety

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.store.*
import com.fishbot.ui.*

/**
 * The one gate every dispatched touch passes through, and the one place that knows whether a run is
 * live. Every touch the bot makes leaves through FishAccessibilityService.tap or .swipe, and both
 * ask here first, so a mistake upstream cannot turn into a finger on his screen.
 *
 * The gold-ticket guard judges at the two places that hand a press to the runner - the frame
 * callback of a normal run and the one of a mode run - and then tap() asks here whether that press
 * was cleared. So a caller added later does not tap blind and does not tap at all: tap() refuses
 * anything the guard did not clear for that point and time, writes why, and the run stops. The two
 * call sites still matter - they are what runs the guard - but a third one cannot get round it.
 *
 * What is not proven: no test asserts that a refused verdict means no gesture end to end. The pieces
 * are tested - the decision, and the clearance the tap demands - but the wire between the guard's
 * verdict and the tap has no test of its own. Do not assume it is covered.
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

    /**
     * When the ticket guard last cleared a press, and where it was.
     *
     * The guard sits in front of the two callers that tap, which keeps the app safe today and leaves
     * a third caller free to bypass it tomorrow with nothing failing. So the clearance is recorded
     * here and the tap itself refuses without one: a new call site does not silently skip the
     * guard, it stops tapping and says why.
     */
    @Volatile
    private var guardClearedAt: Long = 0L

    @Volatile
    private var guardClearedX: Float = 0f

    @Volatile
    private var guardClearedY: Float = 0f

    /** How long a clearance is good for: one press, not a run. */
    private const val CLEARANCE_MS = 3000L

    /** How far from the cleared point a press may be and still be the one that was cleared. */
    private const val CLEARANCE_PX = 140f

    /** Called by the guard when it allows a press. */
    fun guardCleared(x: Float, y: Float, now: Long = System.currentTimeMillis()) {
        guardClearedAt = now
        guardClearedX = x
        guardClearedY = y
    }

    /** True only for the press the guard just allowed. Everything else does not leave. */
    fun guardCovers(x: Float, y: Float, now: Long = System.currentTimeMillis()): Boolean {
        if (guardClearedAt == 0L) return false
        if (now - guardClearedAt > CLEARANCE_MS) return false
        val dx = x - guardClearedX
        val dy = y - guardClearedY
        return dx * dx + dy * dy <= CLEARANCE_PX * CLEARANCE_PX
    }

    /**
     * Why the last press was refused, when the refusal was not the event's fault.
     *
     * A gold-ticket refusal stops the run, but it is not the event failing: counting it would bench
     * a row that is perfectly good after three runs, for the one reason the app is proudest of. Set
     * by the guard and by the tap that refused, read once by the runner.
     */
    @Volatile
    var lastTapRefusal: String = ""

    /** True when the last refused press was the ticket guard's doing. */
    fun refusedForTicket(): Boolean = lastTapRefusal == "ticket"

    /** Test seam: no clearance is inherited from anything that ran before. */
    fun clearGuardForTest() {
        guardClearedAt = 0L
        lastTapRefusal = ""
    }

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

    /**
     * The gate itself. [now] defaults to the monotonic clock, which is the only clock a gesture
     * timestamp may come from: the caller used to pass wall-clock millis while the service stamped
     * the last dispatch with uptime millis, so the subtraction was about fifty years and the rate
     * limit never once refused a touch. The parameter stays for tests that drive time themselves.
     *
     * Synchronized: two capture paths can reach this at the same time, and an unsynchronized
     * check-then-set lets both through.
     */
    @Synchronized
    fun allow(now: Long = android.os.SystemClock.elapsedRealtime(), repeatStep: Boolean = false): Boolean {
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

    /**
     * Stops everything that could touch the screen. Called by every stop path.
     *
     * Monitor-only is restored here on purpose: after any stop the app must refuse touches until a
     * run explicitly arms it again, so a stop can never leave the gate open.
     */
    fun close(reason: String) {
        stopReason = reason
        runActive = false
        monitorOnly = true
    }
}
