package com.fishbot.record

/**
 * The phone's own answer about the last gesture the app dispatched.
 *
 * The tap's Boolean means "the gate cleared the press and the system took it". Whether the system then completed the
 * gesture is a different fact and it arrives later, through the accessibility service's callback: Android cancels a
 * gesture when a finger touches during it, when the screen locks, or when another gesture starts.
 *
 * Assigned, never latched. A latch here is the shape this codebase has had to fix twice already - the bubble's
 * moveOffPress one-shot and the popup dismissal counter that lived for the app's lifetime - and its failure mode is
 * silent: a completed gesture would write nothing, so the first cancellation in a run would mark every press after it.
 *
 * A holder of its own rather than a field inside the runner, because the reading that settles a cancelled press is
 * going to live beside it, and because a holder can be tested without a Context, a Flow or a frame.
 */
class GestureOutcome {

    /** True when the last dispatched gesture was cancelled by the phone. Read by whoever settles that press. */
    @Volatile
    var cancelled: Boolean = false
        private set

    /**
     * When that answer arrived, on the clock the press stamps itself with. 0 when no answer has come.
     *
     * A gesture's answer arrives after the gesture, not at the dispatch: Android calls back when the
     * touch has completed or been cancelled. So the answer for one press can land after the run has
     * already dispatched the next one - a repeat step presses again 250ms later, and a cancelled tap
     * answers inside that gap. Read without its time, that answer was the next press's: a press the
     * phone cancelled marked the press after it as cancelled, which takes a press off the run's count
     * and tells the dead-tap watchdog nothing happened for a press that did.
     */
    @Volatile
    private var cancelledAt: Long = 0L

    /**
     * The callback's answer. A completed gesture is the default reading, so it clears rather than sets.
     *
     * [at] is the arrival time on the caller's clock - the same one the press stamps itself with. It is
     * a parameter rather than read here so this class stays testable without Android.
     */
    fun onOutcome(ok: Boolean, at: Long) {
        // A completion that arrived BEFORE the cancellation being held is the older press's answer, and it
        // does not get to clear a cancellation it predates. Without this, direction 1 was closed and
        // direction 2 was open: press A cancelled (answer at 1300), press B dispatched and cancelled (its
        // answer at 1400), then A's completion finally lands with at = 1300 and wrote cancelled = false
        // over B's - so B settled as a press that left, the run's count went up for a press the phone
        // cancelled, and unchangedTaps never rose. A run whose presses were all cancelled walked on and
        // reported the stage as played. It needs the callbacks out of order, which the main thread's
        // per-frame bitmap work is enough to cause.
        //
        // A completion with no cancellation held clears as before, and a cancellation always writes: only
        // the stale completion is refused.
        // The boundary is inclusive. Two answers can carry the same millisecond, and when they do there is
        // no way to tell the completion from the cancellation it may predate - so the press is not counted
        // as having left, because a press counted as leaving when it was cancelled makes the event read as
        // played and the run walk on doing nothing, which is the failure he cannot see. A strictly newer
        // answer still clears, which is the behaviour that worked.
        if (ok && cancelled && at <= cancelledAt) return
        cancelled = !ok
        cancelledAt = at
    }

    /**
     * The answer, but only when it belongs to a press dispatched at [dispatchedAt] or later.
     *
     * An answer that arrived before this press left is the previous press's answer, and saying so is
     * the whole point of keeping the time: the alternative is charging one press's cancellation to
     * another, which is silent in both directions.
     */
    fun cancelledSince(dispatchedAt: Long): Boolean = cancelled && cancelledAt >= dispatchedAt

    /** After a press has been settled: the next cancellation is a second fact, not this one counted twice. */
    fun clear() {
        cancelled = false
        cancelledAt = 0L
    }
}
