package com.fishbot.learn

import com.fishbot.record.FlowStep
import com.fishbot.store.EventRows

/**
 * The wait a step has earned, learned from its own hits.
 *
 * Every step is taught with one timeout and runs on it for ever. That is a flat guess about the game: a
 * step behind a slow load, or one on a phone running hot, times out while its picture was on the way - and
 * the line he reads blames the event. MatchThreshold fixed the same mistake for matching; this is the same
 * argument about time, and it is deliberately the slowest moving number in the app.
 *
 * What it may do:
 *
 *  - only after five hits, because two or three on a slow phone is not a measurement;
 *  - only between what he taught and half again as much, on the base the run measures on: [floorOf] is his
 *    number plus the pause and [ceilingOf] is half again his number plus the pause, so in search time the
 *    window is his own number at the bottom and half again at the top;
 *  - one fifth of the way per proposal, so a single slow evening cannot set a step's budget;
 *  - never written by this file: [apply] hands back the steps and the caller saves them on the path that
 *    already stores steps, so `waitMs 0` on a row clears it back to the flat timeout without a re-teach.
 *
 * The number it produces is always visible: [note] is what a row says when its wait was learned, so a
 * figure the app invented is never invisible to him.
 */
object WaitBudget {

    /** Below this many hits there is no measurement, only a slow evening. */
    const val MIN_HITS = 5

    /**
     * The ceiling as a share of what he taught: never more than half again.
     *
     * The two places that cap a wait wrote the same rule as `(taught * 3L) / 2L`, so the constant and the
     * arithmetic were two statements of one rule and only one of them could be changed by mistake. They
     * both call [ceilingOf] now. The arithmetic is identical - taught * 1.5 then truncated is the same
     * integer as taught * 3 / 2 for every non-negative taught - and WaitBudgetTest proves it over a range
     * rather than asserting it in a comment.
     */
    const val CEILING_SHARE = 1.5

    /** The longest wait this step may learn its way to, from what he taught it. */
    /**
     * The most a learned wait may be, on the base the run measures on.
     *
     * The pause is added because the learned wait is applied from the tap now: a cap of 1.5 x the taught number on a
     * tap-based number would mean less search than the same rule meant before, by exactly the pause. Read the other
     * way round, the cap still says 1.5 x the taught number of *search*, which is what it always said.
     */
    fun ceilingOf(taughtMs: Long, waitedMs: Int = 0): Long =
        (taughtMs * CEILING_SHARE).toLong() + waitedMs.coerceAtLeast(0).toLong()

    /** The least a learned wait may be, on the same base: the taught number's own search time. */
    fun floorOf(taughtMs: Long, waitedMs: Int = 0): Long =
        taughtMs + waitedMs.coerceAtLeast(0).toLong()

    /** How much of the remaining distance one proposal may close. */
    const val GROWTH_SHARE = 0.2

    /** A change smaller than this is not worth writing to a taught file. */
    const val MIN_CHANGE_MS = 250L

    /**
     * The wait this step should run with, or null when its history does not support a change.
     *
     * [health] is the step's own reading of the ledger. The target is its p90 wait, which is the time its
     * hits actually took to appear - not the slowest one, which a single stalled frame would set.
     */
    fun learn(step: FlowStep, health: AttemptHistory.Health?): Long? {
        if (health == null || health.hits < MIN_HITS || health.p90Wait <= 0L) return null
        val taught = step.timeoutMs
        if (taught <= 0L) return null
        val ceiling = ceilingOf(taught, step.waitedMs)
        val target = health.p90Wait.coerceIn(taught, ceiling)
        // A step with no learned wait runs on what he taught it.
        val current = if (step.waitMs > 0L) {
            step.waitMs.coerceIn(floorOf(taught, step.waitedMs), ceiling)
        } else {
            taught
        }
        if (target <= current + MIN_CHANGE_MS) return null
        val grow = ((target - current) * GROWTH_SHARE).toLong()
        val next = (current + grow.coerceAtLeast(MIN_CHANGE_MS / 2L)).coerceAtMost(ceiling)
        return if (next <= current) null else next
    }

    /**
     * The same list with every step's wait learned from its own history.
     *
     * Pure, and it hands back the list: nothing here writes a file. A step whose history says nothing comes
     * back unchanged, and so does a step that has already reached its ceiling.
     */
    fun apply(
        steps: List<FlowStep>,
        health: Map<String, AttemptHistory.Health>
    ): List<FlowStep> = steps.map { step ->
        val next = learn(step, health[step.id])
        if (next == null) step else step.copy(waitMs = next)
    }

    /**
     * What a row says about a wait the app learned, or null when the step runs on the wait he taught.
     *
     * The row is the only place he sees this number: a budget that grew and is never shown is the app
     * quietly changing his step behind his back.
     */
    fun note(step: FlowStep): String? {
        if (step.waitMs <= 0L) return null
        // The number the run actually waits on, not the one stored. A stored wait outside the window is
        // clamped before it is used, so the caption used to show a number the run would refuse to run on -
        // and it captioned a step with his own timeout, which he already knows.
        val effective = effective(step)
        if (effective == step.timeoutMs) return null
        val seconds = String.format(java.util.Locale.US, "%.1f", effective / 1000.0)
        return "وقت الخطوة $seconds ثانية (اتعلم)"
    }

    /**
     * The wait this step runs on: the stored one, clamped into the window the learner is allowed to write.
     *
     * One function for every reader. FlowRunner's deadline used this clamp, and the three places that
     * describe the deadline - the "learned wait went stale" test, the log line that explains the stop, and
     * the caption on the row - read the stored number instead. So a step whose stored wait was outside the
     * window showed one number, waited another, and the sentence explaining the stop quoted the one it did
     * not use: «الوقت اللي اتعلمته بقى قصير» sent him to re-teach a step whose real problem was his own
     * timeout being too short.
     */
    fun effective(step: FlowStep): Long {
        // His own number first: a timeout he set by hand is not the learner's to narrow. EventRows.readStep
        // already resolves the override into timeoutMs on the way in, so the clamp below usually lands on
        // it anyway - but on a row whose learned wait is larger than his number the learned one won, and
        // the page and the stop line then quoted a number he never typed. The write path stops that for new
        // numbers; this covers the rows already on his phone.
        //
        // Inside the store's window, not merely above zero. A number outside it is not one the run honours -
        // EventRows.timeoutInForce refuses it, whose doc names a hand edit and an older build's number - so a row
        // carrying 90000 was given ninety seconds to appear on every visit, out of the play cap, and then stopped as
        // STEP_OUTGREW_WAIT («الوقت اللي اتعلمته بقى قصير») about a wait that was not stale, quoting 90000 at him.
        if (step.timeoutOverrideMs in EventRows.MIN_TIMEOUT_MS..EventRows.MAX_TIMEOUT_MS) {
            return step.timeoutOverrideMs
        }
        return effectiveFor(step.timeoutMs, step.waitMs, 0L, step.waitedMs)
    }

    /**
     * Whether the pause he left at teach time is already inside the number the run waits by.
     *
     * The base belongs to the number, not to whether it was taught or learned. The taught number contains the pause -
     * the teach stores waited + 8s - and so does a learned one: [learn] takes its target from the p90 of the ledger's
     * `waited=`, and that field is written from [com.fishbot.record.FlowRunner]'s own budget clock, which for a taught
     * step starts at the tap. The one number that is not a loading time is his: the dialog asks for the time the step
     * is given to appear, which is search time.
     *
     * And "his number" means the one in force, not the one stored: an override outside the store's window is refused
     * by [effective] and the taught number is what the run waits by - so the pause is inside it and must not be added
     * again. Read as "nothing stored", those rows - a hand edit, an older build, a restored backup - got the pause
     * twice.
     */
    fun pauseInsideBudget(step: FlowStep): Boolean =
        step.timeoutOverrideMs !in EventRows.MIN_TIMEOUT_MS..EventRows.MAX_TIMEOUT_MS

    /**
     * The same arithmetic, from the three numbers a row carries rather than a built step.
     *
     * [overrideMs] is a timeout he set by hand and zero when the taught one is in force, which is what
     * [EventRows.timeoutInForce] already resolves on the way into a step. This exists so the page can ask
     * the question before it writes - "is his new number lower than what the run waits now" - with the
     * learner's own rule instead of a second copy of it. A learned wait sits above the timeout by design
     * and wins whenever it is larger, so a lower number he sets would change nothing at all.
     */
    fun effectiveFor(taughtMs: Long, learnedMs: Long, overrideMs: Long, waitedMs: Int = 0): Long {
        // The same precedence as [effective]: a number he set is the answer, and the learner only ever
        // moves the taught number.
        // The same window [effective] uses: both callers hand this the raw number from a row, and a row's number can
        // sit outside what the store would keep.
        if (overrideMs in EventRows.MIN_TIMEOUT_MS..EventRows.MAX_TIMEOUT_MS) return overrideMs
        if (taughtMs <= 0L) return 0L
        // The window is on the base the run measures on, so it carries the pause: a learned wait is applied from the
        // tap, and clamping it into the taught number's own window would have cut exactly the pause out of the search
        // time it was learned to need - and would have floored a paused step at 2 seconds of search.
        return if (learnedMs > 0L) {
            learnedMs.coerceIn(floorOf(taughtMs, waitedMs), ceilingOf(taughtMs, waitedMs))
        } else {
            taughtMs
        }
    }
}
