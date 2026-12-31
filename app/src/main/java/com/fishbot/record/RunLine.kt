package com.fishbot.record

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * A row's last run, in the shape a person reads rather than the shape the app stores.
 *
 * The report that leaves the phone used to write the raw fields: `last 1766944800000 3/4 412345ms
 * first 0/4`. An epoch and a millisecond count are internal, and nothing else in the report is in that
 * shape; worse, `first 0/4` reads as "no step was clean" for a run that ended early, which is exactly
 * the misreading the card's «مش مقيس» exists to prevent - and this file is read with no card beside it.
 *
 * So: the time as HH:mm, with the date when it was not today; how far it got; how long it took as
 * m:ss; and the first-try count through [FirstTry], which is the same rule the card uses.
 *
 * Pure, so it can be run: no Context, no view, nothing that needs a device.
 */
object RunLine {

    /**
     * One row's last run.
     *
     * @param at when the run ended, epoch millis
     * @param now the clock the "today" test is made against
     * @param done steps that worked, [of] steps in the row
     * @param ms how long it took; zero means it was never measured, and says so rather than 0:00
     * @param first steps that worked first time; zero means nothing was scored
     */
    fun of(
        at: Long,
        now: Long,
        done: Int,
        of: Int,
        ms: Long,
        first: Int,
        /**
         * The parts of the run the phone was away or teaching, said beside the time rather than inside it.
         *
         * [ms] is already the played time: the one writer (FlowRunner:1968) stores
         * RunClock.playedMs(lastNow, started, away + teach), which subtracts both and clamps at zero. So this
         * function must not subtract them again - doing that printed «7:00 (بعيد 3:00)» for a run that stored
         * 10:00, and put back the unmeasured zero the card had removed. The brackets exist because the row is the
         * one line he sends, and «the bot was slow» and «the phone was away» are different answers.
         */
        awayMs: Long = 0L,
        teachMs: Long = 0L
    ): String {
        val head = "last " + clock(at, now) + " · " + done + "/" + of
        fun mmss(v: Long): String {
            val seconds = (v / 1000L).coerceAtLeast(0L)
            return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
        }
        val took = if (ms > 0L) {
            val away = awayMs.coerceAtLeast(0L)
            val teach = teachMs.coerceAtLeast(0L)
            // A run with neither keeps exactly the line it had: that is the falsifier, and it is why this is a
            // branch rather than an always-on parenthesis.
            if (away == 0L && teach == 0L) {
                " · " + mmss(ms)
            } else {
                // Already played: see the KDoc. Clamped only so a row written by an older build - whose ms was
                // the whole span - still cannot print a negative.
                val played = ms.coerceAtLeast(0L)
                val rest = buildList {
                    if (away > 0L) add("بعيد " + mmss(away))
                    if (teach > 0L) add("تعليم " + mmss(teach))
                }.joinToString(" · ")
                " · " + mmss(played) + " (" + rest + ")"
            }
        } else {
            " · —"
        }
        // The word on its own when the run scored nothing: «مش مقيس من أول مرة» would be a sentence
        // about a measurement that does not exist. A run that recorded steps and none of them first
        // time measured a real zero, and says «0 من أول مرة».
        val firstTry = if (done <= 0) {
            " · " + FirstTry.of(first, done)
        } else {
            " · " + FirstTry.of(first, done) + " من أول مرة"
        }
        return head + took + firstTry
    }

    /**
     * HH:mm, and the date too when it was not today - the report outlives the day it was written.
     *
     * [dayStart] is where the app's day began, the same boundary the report's header names and its ledger is split
     * by. A caller that knows it passes it, so «today» in the file has one definition; a caller that does not - a
     * line read on its own - gets the calendar's day, which is what every line here said before the hour existed.
     * With the hour at 06:00, 01:00 is the day before and the hour alone would have read as today's.
     */
    fun clock(at: Long, now: Long, dayStart: Long? = null): String = try {
        val time = SimpleDateFormat("HH:mm", Locale.US).format(Date(at))
        if (sameDay(at, now, dayStart)) time
        else time + " " + SimpleDateFormat("d/M", Locale.US).format(Date(at))
    } catch (e: Throwable) {
        "—"
    }

    private fun sameDay(a: Long, b: Long, dayStart: Long?): Boolean {
        // The boundary first: it is the answer every other surface in the app gives. It is only used when it was
        // computed from a clock at or after it. The upper bound is the other half, and it is why the calendar test
        // could not simply be replaced: YEAR and DAY_OF_YEAR were wrong at the boundary but they did exclude other
        // dates, and the boundary alone excludes only the past - so a stamp in the future kept its hour and dropped
        // its date, and the report said «النهاردة» about a moment that has not happened.
        if (dayStart != null && b >= dayStart) return a >= dayStart && a <= b
        val one = Calendar.getInstance().apply { timeInMillis = a }
        val two = Calendar.getInstance().apply { timeInMillis = b }
        return one.get(Calendar.YEAR) == two.get(Calendar.YEAR) &&
            one.get(Calendar.DAY_OF_YEAR) == two.get(Calendar.DAY_OF_YEAR)
    }
}
