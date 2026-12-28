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
 * - A purchase sheet over the game stops the run, whatever the picture says. A control that vanished
 *   under a sheet asking for money did not do the step: reading it as landed advances the run into a
 *   screen it never reached, and the ledger then says the press worked.
 * - Otherwise, if the step's own picture is gone from the screen after the press, the press landed. A
 *   claim button that disappears while a counter in a corner is the only visible change, and a control
 *   whose highlight is too small to clear the changed fraction, both look exactly like a missed press to
 *   the pixel test - and both are a press that worked. Stopping there costs the run, the streak and the
 *   bench.
 * - Otherwise it is the three-way stop: a press that missed with nothing over the game, or a press that
 *   missed and the app could not see.
 */
object PressElsewhere {

    sealed class Verdict {
        /** The press landed: carry on with the next step. */
        object Landed : Verdict()

        /** The press did not land: stop with [why]. */
        data class Stop(val why: StopWhy) : Verdict()
    }

    fun of(gone: Boolean, popup: String): Verdict = when {
        // The purchase sheet first, whatever the picture says: a control that vanished under a sheet
        // asking for money did not do the step, and reading it as landed advances a run into a screen
        // it did not reach.
        popup == "yes" -> Verdict.Stop(StopWhy.POPUP_ABOVE)
        gone -> Verdict.Landed
        popup == "no" -> Verdict.Stop(StopWhy.PRESS_ELSEWHERE)
        else -> Verdict.Stop(StopWhy.PRESS_ELSEWHERE_UNSEEN)
    }
}
