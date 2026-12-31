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
 * What is proven: [TapRule] is the wire - one pure verdict, one case per reason, one fixed order -
 * and a gesture is dispatched on [TapRule.Verdict.ALLOW] and on nothing else, at one site. Every
 * refusal writes its reason, and the reason is a name. TapWiringTest calls the real tap and the real
 * swipe and asks [TapGate.dispatched] - the count at the dispatch site itself - whether anything
 * left, so a refusal is proved to leave nothing and an allowed press is proved to leave. The
 * verdict's cases and their order are asserted without a phone at all, by tools/harness's
 * TapVerdictHarness.
 *
 * What is not proven: the one line left is Android's own `dispatchGesture` call. Everything up to it
 * is asserted; that call is the platform's and no test on this box can make it. That is where the
 * boundary is, and it is one line rather than a wire.
 *
 * Defaults are the safe side: monitor only, no run, nothing leaves the app.
 */
/**
 * Where the app's own touchable windows are, in screen pixels.
 *
 * The bubble is a touchable 56dp overlay and the panel is a full window with a dim behind it. Android
 * routes an injected gesture to the topmost touchable window at that point exactly as it routes a
 * finger - so a press that lands inside one of these never reaches the game. It opens the panel, the dim
 * covers the screen, and every later tap of the run lands on the panel or is eaten by the dim. A press
 * that happens to land on the panel's own rows can toggle recording or stop the capture mid-run, which
 * is worse than a step that failed.
 *
 * [BubbleService] publishes this whenever its windows move or open or close, and [TapGate] is the only
 * reader. Null means "no such window", not "unknown": nothing here is guessed.
 */
object AppOverlay {

    /** The bubble's window, or null when there is no bubble. */
    @Volatile
    var bubble: android.graphics.Rect? = null
        private set

    /** The panel's window, or null when the panel is closed. */
    @Volatile
    var panel: android.graphics.Rect? = null
        private set

    /** True while the panel's dim is on screen: the screen is the panel's, not the game's. */
    @Volatile
    var scrimUp: Boolean = false
        private set

    fun publish(bubbleRect: android.graphics.Rect?, panelRect: android.graphics.Rect?, scrim: Boolean) {
        bubble = bubbleRect
        panel = panelRect
        scrimUp = scrim
    }

    /** Every window of ours is gone: the bubble was removed, or the service stopped. */
    fun clear() = publish(null, null, false)
}

object TapGate {

    /** Monitor mode refuses every touch, whatever the runner thinks it is doing. */
    @Volatile
    var monitorOnly: Boolean = true

    /** True only while a run is live. Cleared by every stop path, never restored by itself. */
    @Volatile
    var runActive: Boolean = false
        set(value) {
            // Arming a run clears the dispatch stamp. The 700ms floor is between two presses of the
            // same run, not between the last press of the run before and the first of this one - and
            // it was a static that no fixture reset, so a suite could pass or fail on test order.
            if (value && !field) {
                lastDispatchAt = 0L
                lastClearedAt = 0L
            }
            field = value
        }

    /** Why the last run stopped, for the status line and the log. */
    @Volatile
    var stopReason: String = ""

    /**
     * Why a press at this point must not leave because one of the app's own windows is there, or null
     * when the way is clear.
     *
     * Read here rather than at each caller, for the same reason the ticket clearance is: a caller added
     * later must not be able to skip it. The three answers are distinct because the run's answer differs
     * - a panel or a dim means the screen is not the game and the run stops, while a bubble can be moved
     * out of the way and the press tried again.
     */
    fun overlayRefusal(x: Float, y: Float): String? {
        if (AppOverlay.scrimUp) return "panel"
        AppOverlay.panel?.let { if (it.contains(x.toInt(), y.toInt())) return "panel" }
        AppOverlay.bubble?.let { if (it.contains(x.toInt(), y.toInt())) return "bubble" }
        return null
    }

    /** Last time a gesture was actually dispatched; also how a real finger is told apart. */
    @Volatile
    var lastDispatchAt: Long = 0L

    /**
     * When the gate last let a press through, for the 700ms floor.
     *
     * Its own stamp, and not [lastDispatchAt]. The floor has to be read before the press leaves - that is
     * what a floor is - while "a gesture actually went out" can only be known after Android answers. Written
     * as one field, the floor's own bookkeeping claimed a press had gone out for a gesture the system then
     * refused: the next press was held back for a press the game never saw, and the idle check read the
     * silence after a refusal as "we pressed a moment ago" instead of as an idle screen.
     */
    @Volatile
    var lastClearedAt: Long = 0L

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

    /**
     * How far from the cleared point a press may be and still be the one that was cleared.
     *
     * Two pixels, not a hundred and forty. At 140 the clearance was not "this press" but a circle 280px
     * across on the real screen, good for three seconds - so a call site pressing BESIDE a cleared press
     * did not stop, it passed. That is the one thing this mechanism exists to prevent: the comment above
     * says a new call site does not silently skip the guard, and a 280px circle is a way to skip it
     * without anyone noticing.
     *
     * Two rather than zero for float round-trip, not for distance: the guard writes the point it judged
     * and the tap asks about the point it is about to press, and both callers pass the same two floats
     * (CaptureService's two tap bridges, and TicketGuard's own guardCleared at :273). So the distance on
     * the legitimate path is exactly zero - and it stays zero even though the press is aimed with noise:
     * TouchPoint.inside picks the point, with its wobble, BEFORE the guard is asked, and the same pair
     * goes to the tap. Nothing moves a press between the check and the gesture.
     */
    private const val CLEARANCE_PX = 2f

    /**
     * Called by the guard when it allows a press.
     *
     * The monotonic clock, not the wall clock, and for the reason every gate in CaptureService already
     * gives: [CLEARANCE_MS] is a duration, and the wall clock is not one. Read on the wall clock, a phone
     * whose time is set back - by hand, or by a network correction - keeps a clearance alive for the
     * length of the jump: `now - guardClearedAt` goes negative, nothing expires, and the guard's
     * permission for a screen that no longer exists stands until the clock catches up. That permission
     * is the one thing that lets a press leave, so the length of the jump is the length of the hole.
     */
    fun guardCleared(x: Float, y: Float, now: Long = android.os.SystemClock.elapsedRealtime()) {
        guardClearedAt = now
        guardClearedX = x
        guardClearedY = y
    }

    /** True only for the press the guard just allowed. Everything else does not leave. */
    fun guardCovers(
        x: Float,
        y: Float,
        now: Long = android.os.SystemClock.elapsedRealtime()
    ): Boolean {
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
        set(value) {
            // Counted where the reason is written, so every refusal the guard makes is counted once by the one
            // line that already had to say why - no call site can forget to report it.
            if (value == TICKET) ticketRefusals++
            field = value
        }

    /** How many presses the ticket guard has refused since the last reset. Counted, never inferred. */
    @Volatile
    var ticketRefusals: Int = 0
        private set

    /** The word the guard writes when it refuses a gold ticket. */
    const val TICKET = "ticket"

    /** The word the guard writes when it refuses a purchase confirm he marked. */
    const val PURCHASE = "purchase"

    /** The refusal that is about which app is in front, not about a picture. */
    const val FOREGROUND = "foreground"

    /**
     * The word the service writes when Android would not take the gesture.
     *
     * The gate cleared the press and the gesture was handed over; the system answered no. Without a
     * word of its own this arrived at the runner as an empty refusal - the same reading as a press
     * nothing refused - and the run stopped with the generic sentence, which names the app for
     * something the phone did.
     */
    const val NOT_TAKEN = "not-taken"

    /** The refusal TapRule writes when the automatic run is switched off. */
    const val AUTOPILOT = "autopilot"

    /** Starts the count again, for a line that describes one run rather than the whole process. */
    fun resetTicketCount() {
        ticketRefusals = 0
    }

    /** True when the last refused press was the ticket guard's doing. */
    fun refusedForTicket(): Boolean = lastTapRefusal == TICKET

    /**
     * What the last refused press was refused for, when the guard was the one that refused.
     *
     * The guard holds more than one kind of picture now, and every refusal used to say «زرار التذاكر
     * ظهر» - which for a purchase confirm sends him to wait for tickets that will never run out. The
     * kind travels with the entry he marked, so the sentence names the thing he marked.
     */
    fun refusedFor(): String = if (lastTapRefusal == FOREGROUND) "" else lastTapRefusal

    /**
     * The guard's stop sentence, with how many times it stood in the way during this run.
     *
     * He could see the last refusal and not whether it happened once tonight or fifty times - the same
     * question the press count answers, and the count now travels on the run's end line. One refusal reads
     * exactly as it always did: a number that only ever appears beside «مرة» would turn a single refusal
     * into a statistic. Pure, so the sentence is checked without a phone.
     */
    fun refusalLine(sentence: String, refusals: Int): String =
        if (refusals > 1) sentence + " — امتنع " + refusals + " مرة" else sentence

    /**
     * The press the guard cleared is not the press that will happen.
     *
     * The guard decides from the screen it read, and the bubble moves out of the press before the touch
     * leaves. If it was sitting over the forbidden control, the guard read the bubble and answered "not the
     * button" - a clearance for a screen that no longer exists, followed by a press that lands where the
     * bubble was. Nothing re-checked the guard after the move, so the one case the guard exists for went
     * through with its permission.
     *
     * Called by whatever moves the screen under the press, so the next press is judged on the screen it
     * will actually touch.
     */
    fun clearGuard() {
        guardClearedAt = 0L
    }

    /** Test seam: no clearance is inherited from anything that ran before. */
    fun clearGuardForTest() {
        clearGuard()
        lastTapRefusal = ""
    }

    /**
     * How many gestures actually left the app.
     *
     * It used to be incremented by [allowWhy] - the rate gate, which the service's own tap never
     * calls - so it counted allowed presses rather than dispatches, and the one test that asked
     * whether a tap dispatched anything was asking a counter that path could not move. It is counted
     * at the one dispatch site now ([gestureLeaving]), because that is the only place that can answer
     * the question the guard exists to answer.
     */
    @Volatile
    var dispatched: Int = 0
        private set

    /** Called at the one dispatch site, once Android has taken the gesture. */
    fun gestureLeaving() {
        dispatched++
    }

    /**
     * Starts the count again, for a line that describes one run rather than the whole process.
     *
     * The number is what a run cost him, and the ledger writes it on the run's end line: read without a
     * reset it is the count since the app was started, which grows with every run and answers nothing.
     * Same shape as [resetTicketCount], and called from the one place a run's clock is armed.
     */
    fun resetDispatched() {
        dispatched = 0
    }

    /**
     * True when the app's own window moved out of the way for the press that is about to be read.
     *
     * The bubble is touchable - it is his stop button - so a press that lands on it never reaches the
     * game, and the tap path moves it off the press before the gesture is dispatched. The move repaints
     * the region the press is aimed at: the frame before the press and the frame after it then differ
     * for a reason that has nothing to do with the game, and the effect reading would write that as a
     * press that changed something - which is the reading that tells him his row's controls have stopped
     * answering.
     */
    @Volatile
    private var pressMovedOurWindow: Boolean = false

    /** Called by the one gesture path, when it had to move the bubble before dispatching. */
    fun notePressMovedOurWindow() {
        pressMovedOurWindow = true
    }

    /**
     * Read once, and cleared, by the reading that settles the press it belongs to.
     *
     * Assigned rather than latched, for the reason this codebase has had to fix twice: a flag that
     * stays set marks every press after it.
     */
    fun takePressMovedOurWindow(): Boolean {
        val moved = pressMovedOurWindow
        pressMovedOurWindow = false
        return moved
    }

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
    /** Why a press may not leave, when it may not. One answer, so the caller can act on it. */
    enum class Refusal { NONE, MONITOR_ONLY, NOT_ARMED, RATE_LIMIT }

    @Synchronized
    fun allow(now: Long, repeatStep: Boolean = false): Boolean =
        allowWhy(now, repeatStep) == Refusal.NONE

    /**
     * The same gate, saying which refusal it was.
     *
     * A boolean made every refusal look alike, so the runner had one answer for four different facts:
     * not armed, monitor only, too soon, and - from the tap below - a ticket or a foreign screen. Only
     * one of them is the run being wrong, and the rate limit is not it: a press 300ms after the last
     * one is a press to make on the next frame.
     *
     * [now] is required and is the caller's own clock - the frame's time, for the runner. It used to
     * default to the uptime clock while callers passed frame time, so the two were compared to each
     * other and a frame older than the last dispatch read as a refusal.
     */
    @Synchronized
    fun allowWhy(now: Long, repeatStep: Boolean = false): Refusal {
        // runActive first, and the order is the whole point: close() sets both flags, so a gate closed
        // under a live run answered MONITOR_ONLY and the runner treated it as a wait - which made
        // NOT_ARMED unreachable from every stop path, and left a stopped run waiting for a press that
        // could never leave. A rehearsal is monitorOnly with runActive still true, so it still answers
        // MONITOR_ONLY; only a gate that was closed answers NOT_ARMED.
        if (!runActive) return Refusal.NOT_ARMED
        // No counter here. One stood here until now - refusedInMonitor, incremented on this line and
        // reset with the rest of the run's memory - and nothing in the app ever read it, so the one
        // fact it held was recorded for nobody. The refusal itself is not lost: it is the return
        // value, and both callers act on it. A count is only worth keeping beside a reader that
        // writes a line with a Context in hand, and that reader belongs at a stop path, not here.
        if (monitorOnly) return Refusal.MONITOR_ONLY
        if (now < lastClearedAt) {
            // A stamp newer than this press's own clock is not a press 700ms ago: it is another clock,
            // or the run before this one. Cleared rather than trusted.
            lastClearedAt = 0L
        }
        val gap = if (repeatStep) REPEAT_GAP_MS else MIN_GAP_MS
        if (now - lastClearedAt < gap) return Refusal.RATE_LIMIT
        // The floor's own bookkeeping, not the dispatch stamp: nothing has left the app yet, and the
        // gesture may still be refused. See [lastClearedAt].
        lastClearedAt = now
        return Refusal.NONE
    }

    /** Everything the gate remembers about the run that just ended. */
    fun reset() {
        lastDispatchAt = 0L
        lastClearedAt = 0L
        lastTapRefusal = ""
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
