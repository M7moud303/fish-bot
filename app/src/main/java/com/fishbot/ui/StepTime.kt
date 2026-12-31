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
     * Two cases and no third: an override inside the bounds is his, and anything else means the taught number is
     * the one the run waits by. The number comes from [EventRows.timeoutInForce], the same function the two
     * production callers use, because the row file is not the only writer of a row: a hand edit, an older build or a
     * restored backup puts a number in `timeoutOverrideMs` that the store never saw, and asking `overrideMs > 0`
     * named a wait the run does not use - on the line he reads to decide whether the step is fine.
     */
    fun line(overrideMs: Long, taughtMs: Long, learnedMs: Long = 0L, waitedMs: Int = 0): String {
        val mine = overrideMs in EventRows.MIN_TIMEOUT_MS..EventRows.MAX_TIMEOUT_MS
        // The run's number, not the store's: budgetOf hands the step WaitBudget.effective, and that takes the learned
        // wait when it is longer than the taught one. timeoutInForce stops at the store's window, so a step whose wait
        // grew to 18s printed 12 under the word «المتعلم» - the one word that promises the learned number, on the
        // line he reads to decide whether the step is fine.
        val inForce = if (mine) overrideMs else com.fishbot.learn.WaitBudget.effectiveFor(
            EventRows.timeoutInForce(0L, taughtMs), learnedMs, 0L, waitedMs
        )
        return "وقت الخطوة: " + seconds(inForce) + " ثانية — " + if (mine) "ده وقتك" else "المتعلم"
    }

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

    /**
     * The sentence under the title in the timeout dialog, which asks the same question the title does.
     *
     * The title says which number is in force and whose it is; this says what he can do about it. It asked
     * `timeoutOverrideMs > 0` while the title asked the store's window, so with a number the store never took - a hand
     * edit, a restored backup - the dialog read «وقت الخطوة: 15 ثانية — المتعلم» on one line and «ده وقتك انت اللي
     * كتبته» on the next, with the refused number sitting in the field between them.
     */
    fun message(overrideMs: Long): String = when {
        overrideMs in EventRows.MIN_TIMEOUT_MS..EventRows.MAX_TIMEOUT_MS ->
            "ده وقتك انت اللي كتبته — رجّعه للمتعلم لو عايز اللي اتسجل."
        // A number the store never took. It is not in force, so the title above names the taught one; the field shows
        // what is stored so he can fix it.
        overrideMs > 0L ->
            "الرقم المحفوظ (" + seconds(overrideMs) + " ثانية) بره المدى ومش شغال — اللي فوق هو الوقت المتعلم."
        else -> "ده الوقت المتعلم من التسجيل — تقدر تكتب واحد غيره."
    }

    /** Whether the store would keep this number. The same bounds, read from the one place that owns them. */
    fun inBounds(ms: Long): Boolean = ms in EventRows.MIN_TIMEOUT_MS..EventRows.MAX_TIMEOUT_MS

    /** The bounds, in his words, for the dialog and for the refusal. */
    fun boundsWords(): String =
        "من " + seconds(EventRows.MIN_TIMEOUT_MS) + " لـ " + seconds(EventRows.MAX_TIMEOUT_MS) + " ثانية"
}
