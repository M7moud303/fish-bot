package com.fishbot.record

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
 * Only what the fresh recording cannot state is here. Everything measured from the new picture is measured again -
 * how still the anchor was, whether it came out fragile, what it was called, where the picture was found, how old the
 * crop was - because the old answer is a claim about a picture that no longer exists. [measured] is that other side,
 * written down so the test can hold the two apart.
 */
object StepCarry {

    /** The settings and the learning that survive a re-teach, by key in the step's own JSON. */
    val KEYS: List<String> = listOf(
        // Required or optional, and how well it has held up on real runs.
        "fallback",
        "record",
        // The timeout he set by hand, which the fresh recording cannot state.
        "timeoutOverrideMs",
        // The bar the step is judged by, which a run's own observations may have lowered.
        "threshold",
        // Whether repeating was his decision rather than the recorder's count.
        "repeatChosen",
        // The wait it earned from its own hits.
        "waitMs",
        // What the press declares it changes, and whether that declaration is the app's own.
        "effect",
        "effectDefault"
    )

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
