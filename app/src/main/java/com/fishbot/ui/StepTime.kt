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
     * A measured wait, in seconds - and with a tenth under ten seconds, because a wait is not a budget.
     *
     * `seconds` rounds to the nearest whole second, which is right for a step's timeout: a budget of 12000 is «12»
     * and nobody wants «11.8». A *wait* is a different number: it runs from the step's start to the match, the step
     * starts at the last press plus the learned gap, and frames arrive about two and a half times a second - so the
     * first lock after a step starts has waited under 400ms, which is the ordinary case and not an edge. Rounded,
     * that prints «0 ثانية» and a 900ms wait prints «1 ثانية»: the row would erase exactly the difference it exists
     * to show, a step found on its first look against one that took its time.
     *
     * Ten seconds is where the tenth stops mattering and the whole number reads better.
     */
    fun waited(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        return if (safe < 10_000L) String.format(java.util.Locale.US, "%.1f", safe / 1000.0) else seconds(safe)
    }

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
