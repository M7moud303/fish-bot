package com.fishbot.ui

import com.fishbot.record.RunLedger
import com.fishbot.record.StopWhy
import com.fishbot.store.EventStore

/**
 * What the row card may say about an event's last run, decided in one place.
 *
 * The card used to print «تمام، N خطوات من غير وقفة» whenever the stop note was blank and the row
 * was not benched - and a blank stop note covers three different situations: the run was clean, the
 * run was cut off before anything wrote an end, and the app stopped for its own reason. So «تمام»
 * was also printed for a run that died at step 2, which is the most misleading sentence on the
 * screen.
 *
 * The rule that removes the whole class: «تمام» is printed by the clean finish and by nothing else.
 * Every path that cannot prove a clean finish falls to stopped, cut off or never ran.
 *
 * The second rule, which holds everywhere on this screen: a number that was never measured is not a
 * zero. It shows as the bar being absent when there is no total to divide by, as «مش مقيسة» on a
 * fragile count nothing has scored, and as «مش مقيس» on a first-try count from a run that ended
 * before a step could be scored. Three places, one rule - a zero is a measurement, and it is only
 * printed when something measured it.
 *
 * The decision is a pure function of the two records and a clock formatter, so it can be tested
 * without a phone and without a run: [of] takes [EventStore.LastRun], which the runner fills, and
 * [RunLedger.RunStart] for the run that began and never ended.
 */
object RowVerdict {

    /** The states a row can be in. There is no default that means «تمام». */
    enum class State {
        /** No run at all, and none in progress. */
        NEVER,

        /**
         * It ran - the count says so - but nothing about the last run was recorded.
         *
         * A row from before the runner wrote a run object has a count and no record. Saying
         * «لسه ماتشغّلش» about it would be the same lie as saying «تمام»: the card knows it ran and
         * does not know how it went, so it says that.
         */
        RAN_UNRECORDED,

        /** A run began and never ended. No bar: a proportion nobody recorded is not a proportion. */
        CUT,

        /** A run ended on a reason. The bar shows how far it got, in the warn tone. */
        STOPPED,

        /** A run finished the whole event with nothing passed over. The only state that says «تمام». */
        DONE,

        /** A run finished, but passed over steps on the way: the event was not fully played. */
        DONE_SKIPPED,

        /**
         * A run played and the stage never confirmed it closed, so nothing was credited.
         *
         * Not DONE: a clean line here was the card printing the previous run, and the day counted
         * nothing at all. Not STOPPED either - nothing stopped it.
         */
        RAN_UNCONFIRMED,

        /**
         * A run that walked the path and pressed nothing: it finished, and it played nothing.
         *
         * Its record has an empty reason, nothing passed over and every step done - the exact shape of
         * a clean run - so it fell into DONE and the card said «تمام» about the one ending he opens the
         * event to understand. The runner's own status line for the same run says «خلص من غير أي دوسة».
         */
        RAN_NO_PRESS
    }

    /**
     * What the card draws.
     *
     * [line] is the run line with its date - no claim is made without one. [note] is the reason in
     * the runner's own words, taken from what it stored rather than rebuilt here. [bar] is null when
     * there is no honest proportion to draw, and [warn] says the bar is drawn in the warn tone.
     */
    data class Verdict(
        val state: State,
        val line: String,
        /**
         * The same claim, short enough for the list row's subtitle.
         *
         * Most of his reading of an event happens in the list, not on the card, so the short form
         * says the state in the same words the long one uses - it drops the date, the «آخر تشغيل»
         * and the second line, and keeps only what changes his mind about pressing the row.
         */
        val short: String,
        val note: String,
        val bar: Float?,
        val warn: Boolean,
        /**
         * How many times it ran and when the last one was, in one line: «اشتغل 3 مرات · آخرها 21:40».
         *
         * Empty when it never ran. The time is the last run's own, never the row's update stamp -
         * a rename is not a run, and a card that stamped the row said "last run ten seconds ago"
         * about a row taught ten seconds ago.
         */
        val history: String = ""
    )

    /**
     * The decision.
     *
     * [unfinished] wins over [lastRun]: a run that began and never ended is the last thing that
     * happened, even when an older run left a record behind it.
     *
     * [stamp] formats a wall-clock time the way the card already does, so this stays pure and the
     * date in every line is the card's own date format.
     */
    fun of(
        lastRun: EventStore.LastRun?,
        unfinished: RunLedger.RunStart?,
        runs: Int,
        /**
         * The row's own last-run time, from stats.lastRunAt with the run object's time as the fallback.
         *
         * The runner does not always write a run object - on rows from before it did, and until it
         * does - so the count and the time can outlive the record. The history line uses this, never
         * the row's update stamp: a rename is not a run.
         */
        lastRunAt: Long,
        /**
         * The row's stop note, printed only where the card has nothing better of its own.
         *
         * A row that ran with no run record still has whatever the last stop said, and that is what
         * actually happened - the missing timestamp is the app's gap, not his answer.
         */
        stopNote: String = "",
        /**
         * When the runner last recorded an interrupted run, and at which step.
         *
         * The ledger's open run says the same thing while it is still open, but a killed run is
         * closed at the next start - so after a kill the ledger has nothing to show and the row fell
         * back to the run before it. This is the row's own record of that run, and it only wins while
         * it is newer than the last run that ended.
         */
        interruptedAt: Long = 0L,
        interruptedStep: Int = 0,
        stamp: (Long) -> String
    ): Verdict {
        val history = historyOf(runs, lastRunAt, stamp)
        if (unfinished != null) {
            // It began and nothing wrote an end. The only honest sentence is that it was cut off,
            // and the only honest bar is none.
            return Verdict(
                state = State.CUT,
                line = "آخر تشغيل " + stamp(unfinished.at) + " · اتقطع قبل ما يخلص",
                short = "اتقطع قبل ما يخلص",
                // The fix only: the line above already says it was cut off, and the card has no
                // room for the same fact twice.
                note = StopWhy.RUN_CUT_OFF.next,
                bar = null,
                warn = true
            )
        }
        if (interruptedAt > lastRunAt) {
            // A run was interrupted and nothing wrote an end for it, and it is newer than the last
            // run that did end. The cut-off sentence with the step it reached, and no bar: a
            // proportion nobody recorded is not a proportion.
            return Verdict(
                state = State.CUT,
                line = "آخر تشغيل " + stamp(interruptedAt) + " · اتقطع قبل ما يخلص" +
                    if (interruptedStep > 0) " عند الخطوة $interruptedStep" else "",
                short = "اتقطع قبل ما يخلص",
                note = StopWhy.RUN_CUT_OFF.next,
                bar = null,
                warn = true
            )
        }
        if (lastRun == null) {
            // A count with no record is not "never ran": the row knows it ran and does not know how.
            if (runs > 0) {
                return Verdict(
                    state = State.RAN_UNRECORDED,
                    // Only the time line is replaced. What actually happened, if the row recorded it,
                    // still prints - and nothing asks him to run it again for the card's benefit.
                    line = "اشتغل قبل كده — آخر تشغيل مش مسجل",
                    short = "اشتغل قبل كده",
                    note = stopNote,
                    bar = null,
                    warn = false,
                    history = history
                )
            }
            return Verdict(
                state = State.NEVER,
                line = "لسه ماتشغّلش",
                short = "ماتشغّلش",
                note = "أول تشغيل هيكون من الزرار تحت",
                bar = null,
                warn = false
            )
        }
        // A run that played and could not be confirmed: said before anything that would call it a
        // finish, because the reason field is empty by construction here - it reached the end.
        if (lastRun.unconfirmed) {
            return Verdict(
                state = State.RAN_UNCONFIRMED,
                line = "آخر تشغيل " + stamp(lastRun.at) + " · اتلعب، والمرحلة مش متأكدة إنها قفلت",
                short = com.fishbot.record.Marks.UNCONFIRMED,
                note = "مش محسوبة نجاح ولا فشل — التطبيق مش عارف المرحلة قفلت ولا لأ",
                bar = fraction(lastRun.done, lastRun.of),
                warn = true,
                history = history
            )
        }
        // A run that walked the path and pressed nothing, said before anything that would call it a
        // finish: its reason is empty and it reached the end, which is the clean run below. Nothing
        // was passed over and nothing was played - that is its own ending, not «تمام».
        if (lastRun.why.isBlank() && lastRun.tries <= 0) {
            return Verdict(
                state = State.RAN_NO_PRESS,
                line = "آخر تشغيل " + stamp(lastRun.at) + " · مشى الحدث من غير أي دوسة — مش محسوب نجاح",
                short = "من غير دوسة",
                note = "مفيش خطوة اتطابقت — شوف صور الخطوات",
                bar = fraction(lastRun.done, lastRun.of),
                warn = true,
                history = history
            )
        }
        // A finished run with steps passed over is not a clean finish, whatever its reason field
        // says: the event was not played in full.
        if (lastRun.why.isBlank() && lastRun.skipped > 0) {
            return Verdict(
                state = State.DONE_SKIPPED,
                line = "آخر تشغيل " + stamp(lastRun.at) + " · خلص — بس عدّى " +
                    Steps.of(lastRun.skipped) + ". الحدث مش كامل.",
                short = "خلص · عدّى " + Steps.of(lastRun.skipped),
                note = "",
                bar = 1f,
                warn = true,
                history = history
            )
        }
        if (lastRun.why.isNotBlank()) {
            // The step the run was waiting on, not the number of steps it got through. lastRun.done is
            // FlowRunner.lastRun's stepIndex - a 0-based index - so the sentence said «الخطوة 0» for a run
            // that stopped at the first step, and one less than the truth everywhere else. The bar keeps
            // the count, because there the number really does mean how far it got.
            val atStep = minOf(StopWhy.stepNumber(lastRun.done), lastRun.of)
            return Verdict(
                state = State.STOPPED,
                line = "آخر تشغيل " + stamp(lastRun.at) + " · وقفت عند الخطوة " +
                    atStep + " من " + lastRun.of,
                short = "وقف عند " + atStep + " من " + lastRun.of,
                // The runner composed this line already, in StopWhy's own words. The card prints it
                // rather than writing a second version of the same stop.
                note = lastRun.why,
                bar = fraction(lastRun.done, lastRun.of),
                warn = true,
                history = history
            )
        }
        // The report's own condition, applied here so the card and the file cannot disagree: a run that reached fewer
        // steps than the event has did not finish, whatever its reason field says - including an old record whose why
        // is empty because the field did not exist yet. Without this the card said «تمام، 7 من غير وقفة» about a run
        // the report counted as stopped, and a run that died at 3 of 7 on an older build read as complete.
        if (lastRun.of > 0 && lastRun.done < lastRun.of) {
            val atStep = minOf(StopWhy.stepNumber(lastRun.done), lastRun.of)
            return Verdict(
                state = State.STOPPED,
                line = "آخر تشغيل " + stamp(lastRun.at) + " · وقفت عند الخطوة " + atStep + " من " + lastRun.of,
                short = "وقف عند " + atStep + " من " + lastRun.of,
                note = "",
                bar = fraction(lastRun.done, lastRun.of),
                warn = true,
                history = history
            )
        }
        return Verdict(
            state = State.DONE,
            line = "آخر تشغيل " + stamp(lastRun.at) + " · تمام، " + Steps.of(lastRun.of) +
                " من غير وقفة",
            short = "تمام · " + Steps.of(lastRun.of) + " · " + firstOf(lastRun) + " من أول مرة",
            note = "",
            bar = 1f,
            warn = false,
            history = history
        )
    }

    /**
     * «اشتغل 3 مرات · آخرها 21:40», or empty when it never ran.
     *
     * The count is [Counts.times]' now. This was the fourth copy of the counting rule, and the one
     * that stopped short of its last form: the row said «11 مرات» where Arabic says «11 مرة», on the
     * one line a row he has run for weeks keeps showing.
     */
    private fun historyOf(runs: Int, lastAt: Long, stamp: (Long) -> String): String {
        if (runs <= 0) return ""
        val times = Counts.times(runs)
        return if (lastAt > 0L) "اشتغل $times · آخرها " + stamp(lastAt) else "اشتغل $times"
    }

    /**
     * How many steps worked on their first try, or the honest word for not having measured it.
     *
     * A run that never got that far has none, and a zero there would read as "every step needed a
     * second go" - the same rule as «مش مقيسة» on the fragile count.
     */
    private fun firstOf(lastRun: EventStore.LastRun): String = firstOf(lastRun.first, lastRun.done)

    /**
     * The same rule for a bare count, so the two cards that show it cannot drift.
     *
     * EventDetailPage's run line printed «0 منهم من أول محاولة» for a run that died on its first step,
     * while this card printed «مش مقيس» for the same field on the same screen: a zero there reads as
     * "every step needed a second go", which is a claim about steps the run never attempted.
     */
    fun firstOf(first: Int, done: Int): String = com.fishbot.record.FirstTry.of(first, done)

    /** How far the run got, or null when there is no total to divide by. */
    private fun fraction(done: Int, of: Int): Float? {
        if (of <= 0) return null
        return (done.toFloat() / of.toFloat()).coerceIn(0f, 1f)
    }
}
