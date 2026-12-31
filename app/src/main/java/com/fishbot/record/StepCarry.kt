package com.fishbot.record

import org.json.JSONArray
import org.json.JSONObject

/**
 * What a step keeps when it is taught again, by control - one list, for both writers.
 *
 * A re-teach rebuilds every step out of the fresh recording, so everything he set on a step and everything a run
 * learned about it used to be wiped: he answered «بتتكرر» on a button, or a run earned it a longer wait, then
 * re-taught the same button - which the app itself encourages, since a fresh teach is what clears a bench - and both
 * went back to zero. The row writer carried four keys and the mode writer nine, and the two lists drifted: the row's
 * own comment promised what its list did not deliver, and `repeatChosen` and `waitMs` are written only by the page
 * and by the run, so the carry is the only route either of them has into a fresh step.
 *
 * The rule the whole list obeys, and the one the night kept breaking: history follows the control, measurements
 * follow the picture. A score, a record or a wait belongs to the button he presses; a fragility, an anchor, a crop age
 * or a best score belongs to the crop that showed it. When a re-teach keeps the control, its history comes with it;
 * when the picture changes, everything measured on the old one goes.
 *
 * Only what the fresh recording cannot state is here. Everything measured from the new picture is measured again -
 * how still the anchor was, whether it came out fragile, what it was called, where the picture was found, how old the
 * crop was - because the old answer is a claim about a picture that no longer exists. [measured] is that other side,
 * written down so the test can hold the two apart.
 */
object StepCarry {

    /**
     * The settings and the learning that survive a re-teach, by key in the step's own JSON.
     *
     * "threshold" was on this list under the comment "the bar the step is judged by, which a run's own observations may
     * have lowered", and it was wrong: the bar belongs to the picture. Every raise it ever earned was earned on the old
     * crop, and a fresh crop has never been looked for - so carrying it judged new art by a number measured on art that
     * is gone, and the step timed out under a line nothing could match. The number a new picture starts at is the one
     * he taught, which is what ThresholdPolicy.afterNewPicture says and what the two doors that hand a step a new
     * picture now write.
     */
    val KEYS: List<String> = listOf(
        // Required or optional, and how well it has held up on real runs.
        "fallback",
        "record",
        // The timeout he set by hand, which the fresh recording cannot state.
        "timeoutOverrideMs",
        // Whether repeating was his decision rather than the recorder's count.
        "repeatChosen",
        // The wait it earned from its own hits.
        "waitMs",
        // And the base that number is on. The marker is meaningless on its own and the number is ambiguous without
        // it: carried without the marker, a rebased wait arrived on the new step looking like one learned before the
        // base moved, and the next pass added the pause to it a second time.
        "waitBase",
        // What the press declares it changes, and whether that declaration is the app's own.
        "effect",
        "effectDefault"
    )

    /**
     * Whether a step that was just given a new picture keeps the history it earned: only when it is still the same
     * control.
     *
     * The control key is minted from the picture and its action, so an equal key means the same button pressed the
     * same way - and the scores and attempts belong to that button, not to the crop that shows it. A repair that
     * presses the same button keeps them; one that lands on a different control has nothing to hang them on. The two
     * candidate paths have no crop to mint a key from at all, so they always drop both - [newControl] empty is that
     * case.
     */
    fun keepsHistory(oldControl: String, newControl: String): Boolean =
        newControl.isNotBlank() && oldControl == newControl

    /**
     * The record as it should cross into a step that shows a new picture of the same control.
     *
     * The attempts and the hits belong to the button he presses and come with it. The scores and the best score were
     * measured on the crop that no longer exists - and the scores are the only thing that lowers a bar
     * (AdaptiveThreshold.effective reads them and nothing else). Carried whole, a repair handed the new picture a bar
     * the old one earned: the step ran at a number nothing had measured on the picture it now shows, which is the one
     * direction this file's own rule forbids.
     *
     * A copy, not the argument: the carry paths put the same instance into the new step, so mutating it here would
     * also clear the record of the step it was carried from.
     */
    fun recordForNewPicture(record: JSONObject): JSONObject {
        val out = JSONObject()
        for (key in record.keys()) out.put(key, record.get(key))
        out.put("scores", JSONArray())
        // The key the reader reads: EventRows.recordJson writes the best under "best" and recordOf takes it
        // back from "best", so the copy has to clear that one. Written as "bestScore" this line put a dead key
        // beside the real one and the new picture kept the old crop's best - the number this function exists to
        // drop.
        out.put("best", -1.0)
        return out
    }

    /**
     * The keys that are deliberately not carried: every one of them is a measurement of the picture that was just
     * replaced, and carrying one would describe a crop that no longer exists.
     */
    val measured: List<String> = listOf(
        // `seen` is the best score the picture being replaced ever reached, and Fragility.after reads it to say
        // «الدرجة نزلت من 94% لـ 71%». Carried across a re-teach it compares two different crops, and the new
        // picture cannot better its own best until it beats a number measured on one that no longer exists -
        // so the number that decides `fragile` goes where `fragile` already goes.
        "seen",
        "stable", "stableNear", "fragile", "anchor", "draft", "screen", "label",
        "image", "mask", "x", "y", "pressFx", "pressFy", "matchX", "matchY", "fw", "fh",
        "proof", "proofRunnerUp", "cropAgeMs", "stableGapMs", "waitedMs", "timeoutMs"
    )
}
