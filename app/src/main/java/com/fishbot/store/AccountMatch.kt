package com.fishbot.store

/**
 * The two numbers the app uses to answer "which account is on screen", in one place.
 *
 * They are not the same number, and the gap is deliberate rather than accidental: the two readers look at different
 * frames, and only one of them writes.
 *
 * - [RUN_FRAME] is used by [AccountIdentity.resolve], against the half-resolution projection frame the capture path
 *   already holds. It is the stricter of the two because this is the reader that moves the active account and writes
 *   `acct=` into every later ledger line: a wrong match here labels a whole run with the wrong account.
 * - [SCREENSHOT] with [SCREENSHOT_MARGIN] is used by [AccountResolver.observeFrame], against a full-resolution
 *   screenshot, and only reads.
 *
 * A frame scoring between the two is the same account to the reader and no account at all to the switcher. That is the
 * safe side, and it is left alone: the measurement that would justify one number does not exist yet, and the log line
 * in [AccountIdentity.resolve] is what will produce it.
 */
object AccountMatch {

    /** The threshold on the run's own frame, in [AccountIdentity]. */
    const val RUN_FRAME = 0.88

    /** The threshold on a full-resolution screenshot, in [AccountResolver]. */
    const val SCREENSHOT = 0.86

    /** How far clear of the runner-up [SCREENSHOT] has to be before the screenshot path believes a match. */
    const val SCREENSHOT_MARGIN = 0.04

    /**
     * The floor a search is made at when the score itself is what is being measured, not a match decided.
     *
     * Not a decision threshold and nothing may treat it as one: a search made at [RUN_FRAME] can only report scores
     * at or above it, which is a measurement that agrees with itself. The frame scoring 0.87 - the exact case the gap
     * between the two numbers is about - returns null at 0.88 and would never appear in the log.
     */
    const val MEASURE_FLOOR = 0.50
}
