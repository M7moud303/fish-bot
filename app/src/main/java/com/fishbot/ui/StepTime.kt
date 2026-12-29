package com.fishbot.ui

import com.fishbot.store.EventRows

/**
 * A step's wait, in the words of the two numbers the row actually carries.
 *
 * The row keeps a taught timeout and, beside it, a number he set by hand - `timeoutOverrideMs` - and
 * the runner honours the hand-set one when it is a usable number (EventRows.timeoutInForce). Until this
 * existed nothing could write one, so a step that needed a longer wait could only be fixed by teaching
 * the whole event again and pausing for exactly the right number of seconds, which nobody would guess.
 *
 * The words live here rather than in the dialog so the line on the step and the dialog's own title are
 * the same sentence, and so the two cases - his number, and the taught one - can be asserted without a
 * screen. Seconds are whole: the row stores milliseconds, and a wait is never useful to the tenth.
 */
object StepTime {

    /** The number in seconds, rounded to the nearest whole one and never shown as a fraction. */
    fun seconds(ms: Long): String = ((ms.coerceAtLeast(0L) + 500L) / 1000L).toString()

    /**
     * Which number is in force, and whose it is.
     *
     * Two cases and no third: a stored override inside the bounds is his, and anything else means the
     * taught number is the one the run waits by. The store already zeroes an override outside the
     * bounds on the way in, so this only has to say which of the two it has.
     */
    fun line(overrideMs: Long, taughtMs: Long): String =
        if (overrideMs > 0) "وقت الخطوة: " + seconds(overrideMs) + " ثانية — ده وقتك"
        else "وقت الخطوة: " + seconds(taughtMs) + " ثانية — المتعلم"

    /**
     * What he typed, in milliseconds, or null when it is not a whole number of seconds at all.
     *
     * Bounds are [inBounds], not this: a number that parses can still be refused, and the dialog says
     * the bounds when it is - refusing where the store refuses rather than clamping silently.
     */
    fun parseSeconds(text: String): Long? {
        val n = text.trim().toLongOrNull() ?: return null
        if (n <= 0L) return null
        // A number that would overflow the multiplication is not a wait; the bound check refuses it
        // anyway, and this keeps the arithmetic honest for a text field anyone can type into.
        if (n > 1_000_000L) return null
        return n * 1000L
    }

    /** Whether the store would keep this number. The same bounds, read from the one place that owns them. */
    fun inBounds(ms: Long): Boolean = ms in EventRows.MIN_TIMEOUT_MS..EventRows.MAX_TIMEOUT_MS

    /** The bounds, in his words, for the dialog and for the refusal. */
    fun boundsWords(): String =
        "من " + seconds(EventRows.MIN_TIMEOUT_MS) + " لـ " + seconds(EventRows.MAX_TIMEOUT_MS) + " ثانية"
}
