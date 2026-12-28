package com.fishbot.safety

/**
 * Whether a press may leave the app, as one answer with one name per reason.
 *
 * The tap answered this with four inline checks, each returning false on its own, and the swipe with
 * four of its own, in a different order. Nothing named the verdict, so no test could ask what the app
 * decided and whether it dispatched on that decision: the guard's decision was tested, the clearance
 * the tap demands was tested, and the wire between them was a handful of `return false`s that a
 * reader had to believe.
 *
 * [judge] is that wire, as one function with no Android in it - no service, no window, no touch, no
 * clock - so every outcome can be asked for by name and the order can be asserted instead of read.
 *
 * The order is the safety order, and it lives here rather than in the two callers: the reasons a
 * press must not leave, cheapest first, with the one that has a side effect - moving the bubble -
 * last, so a press that was never going to leave does not move anything of his first.
 *
 * A verdict is the whole answer. [Verdict.ALLOW] is the only one a gesture may be dispatched on, and
 * [Verdict.refusal] is the word the gate records for it.
 *
 * That word is not a sentence: the runner maps it to one, and the mapping lives in one place
 * (FlowRunner's refusal branch). Five of the words are mapped to their own reasons - the ticket button,
 * a purchase confirm, the autopilot being off, the bubble and the panel over the press - and the rest to
 * the generic refusal. The catch-all
 * that read every other word as «زرار ممنوع» is what made a switched-off autopilot read as a forbidden
 * button, so a new verdict needs its mapping checked there rather than assumed.
 */
object TapRule {

    enum class Verdict(val refusal: String) {
        /** The only verdict a gesture may be dispatched on. */
        ALLOW(""),
        MONITOR_ONLY("monitor"),
        NOT_ARMED("no run"),

        /** The ticket guard did not clear this press. The word the runner counts by. */
        NOT_CLEARED(TapGate.TICKET),
        AUTOPILOT_OFF("autopilot"),
        PANEL("panel"),

        /** The bubble is over the press. It can be moved and the press judged again. */
        BUBBLE("bubble"),

        /** A report says another app is in front, and the press was aimed at the game. */
        NOT_THE_GAME("foreground");

        val allowed: Boolean get() = this == ALLOW
    }

    /**
     * Everything the verdict depends on, read once by the caller and passed in.
     *
     * [cleared] is nullable on purpose: a tap asks the guard whether it cleared this press, and a
     * swipe has no ticket clearance to show. Null is "nothing asked", which is not the same answer as
     * "asked and not cleared" - and only the second one refuses.
     */
    data class Press(
        val x: Float,
        val y: Float,
        val monitorOnly: Boolean,
        val runActive: Boolean,
        val cleared: Boolean?,
        val autopilot: Boolean,
        /** [TapGate.overlayRefusal]'s answer at the press: null, "bubble" or "panel". */
        val overlay: String?,
        val foreground: String,
        /** False only when a report names another app. An empty report is not a refusal. */
        val theGame: Boolean
    )

    /**
     * The one decision. Every case is one reason, and the first that applies wins.
     *
     * The order is what makes this a rule rather than a list: a press in monitor mode is not a press
     * with a stale clearance, and a refusal that is cheap to detect must not be described as the one
     * that costs a window move. Asserted by TapVerdictHarness, case by case and pair by pair.
     */
    fun judge(p: Press): Verdict {
        // A stopped gate first, and the order is the point: every stop path sets both flags, so a gate
        // closed under a live run used to answer MONITOR_ONLY and the runner treated it as a wait - the
        // same correction TapGate.allowWhy carries. A rehearsal is monitor-only with the run still
        // armed, so it still answers MONITOR_ONLY; only a gate that was closed answers NOT_ARMED.
        if (!p.runActive) return Verdict.NOT_ARMED
        if (p.monitorOnly) return Verdict.MONITOR_ONLY
        if (p.cleared == false) return Verdict.NOT_CLEARED
        if (!p.autopilot) return Verdict.AUTOPILOT_OFF
        if (p.overlay == "panel") return Verdict.PANEL
        if (p.overlay == "bubble") return Verdict.BUBBLE
        if (!p.theGame) return Verdict.NOT_THE_GAME
        return Verdict.ALLOW
    }

    /**
     * What the log says about a verdict, in the words the log already used.
     *
     * An exhaustive `when` on purpose: a new reason does not compile until it has a line, so a
     * refusal can never be refused silently again. [Verdict.ALLOW] has no line - there is nothing to
     * report about a press that leaves.
     */
    fun line(v: Verdict, p: Press): String = when (v) {
        Verdict.ALLOW -> ""
        Verdict.MONITOR_ONLY -> "gesture refused: monitor mode or no live run"
        Verdict.NOT_ARMED -> "gesture refused: monitor mode or no live run"
        Verdict.NOT_CLEARED -> "tap refused: the ticket guard did not clear this press"
        Verdict.AUTOPILOT_OFF -> "gesture refused: autopilot is off"
        Verdict.PANEL -> "gesture refused: the panel is over the screen"
        Verdict.BUBBLE -> "gesture refused: the bubble is at (${p.x.toInt()},${p.y.toInt()})"
        Verdict.NOT_THE_GAME -> "gesture refused: ${p.foreground} is in front, not the game"
    }

    /** The line he can act on himself, or null when the reason is not his to fix. */
    fun userLine(v: Verdict): String? =
        if (v == Verdict.BUBBLE) "الفقاعة في نص الدوسة — اسحبها من مكانها" else null
}
