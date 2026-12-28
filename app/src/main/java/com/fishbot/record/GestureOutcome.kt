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

    /** The callback's answer. A completed gesture is the default reading, so it clears rather than sets. */
    fun onOutcome(ok: Boolean) {
        cancelled = !ok
    }

    /** After a press has been settled: the next cancellation is a second fact, not this one counted twice. */
    fun clear() {
        cancelled = false
    }
}
