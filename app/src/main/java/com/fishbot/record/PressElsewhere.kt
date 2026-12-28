package com.fishbot.record

/**
 * What a press whose change landed outside the step's box means.
 *
 * Pulled out of the runner so the decision can be tested without a frame: the branch it belongs to needs
 * a before-and-after bitmap pair and a matcher, and a decision that ends a run must not be reachable only
 * from code that no test can stand up.
 *
 * Two facts, in this order:
 *
 * - If the step's own picture is gone from the screen after the press, the press landed, whatever the
 *   popup says. A claim button that disappears while a counter in a corner is the only visible change,
 *   and a control whose highlight is too small to clear the changed fraction, both look exactly like a
 *   missed press to the pixel test - and both are a press that worked. Stopping there costs the run, the
 *   streak and the bench.
 * - Otherwise it is today's three-way stop: a purchase window he can close, a press that missed with
 *   nothing over the game, or a press that missed and the app could not see.
 */
object PressElsewhere {

    sealed class Verdict {
        /** The press landed: carry on with the next step. */
        object Landed : Verdict()

        /** The press did not land: stop with [why]. */
        data class Stop(val why: StopWhy) : Verdict()
    }

    fun of(gone: Boolean, popup: String): Verdict = when {
        gone -> Verdict.Landed
        popup == "yes" -> Verdict.Stop(StopWhy.POPUP_ABOVE)
        popup == "no" -> Verdict.Stop(StopWhy.PRESS_ELSEWHERE)
        else -> Verdict.Stop(StopWhy.PRESS_ELSEWHERE_UNSEEN)
    }
}
