package com.fishbot.record

/**
 * How long the app waits before it offers an event again, and from when.
 *
 * This is the app's own pacing and nothing else. It is not a claim about the game's counter: the game renews
 * attempts and gives more than one, so "played today" was never something the app could know. A hold says only what
 * this bot did, and it is still what stops a restart walking straight back into the event it just finished.
 *
 * One hold per member, through [holdFor]: a run that finished cleanly holds that event for [AFTER_DONE_MS], and
 * anything else - a failure, a stop, a run that never started - holds it for nothing. The queue reads it through
 * [held], which carries the moment the hold is measured from as well as its length.
 */
object HoldPolicy {

    /**
     * The hold after a run that finished cleanly.
     *
     * Half an hour is the app's own pace: long enough that a restart does not replay the event it just
     * finished, short enough that an event the game has renewed is offered again in the same session.
     */
    const val AFTER_DONE_MS = 30 * 60_000L

    /**
     * The hold after a run that did not finish, or that never started: none.
     *
     * A failed event is either worth another try on the next scan or is on its way to being benched by its
     * own failure count - EventStore.FAILS_TO_BENCH in a row and the row is out until he re-teaches it. Waiting half an hour
     * first changes neither: it only makes the retry the failure count is designed to make happen arrive
     * half an hour late, and it leaves him watching a bot that is not doing anything about the event that
     * just failed.
     */
    const val AFTER_OTHER_MS = 0L

    /**
     * How far apart two stamps may be and still be the same run's.
     *
     * [lastRunAt] is not the run's start: it is written when the result is recorded (EventStore.noteSuccess and
     * noteFailure), and on the clean-finish path markFinished runs first - so finishedAt is a few milliseconds
     * BEFORE lastRunAt, and a strict `finishedAt >= lastRunAt` held only when both landed in the same millisecond.
     * Every clean finish therefore answered AFTER_OTHER_MS and the next scan in the same run offered the event again,
     * which is the one thing the hold exists to stop.
     *
     * The tolerance is five seconds, not a minute: noteFailure writes the same stamp, and only markFinished writes
     * finishedAt - so an event that finished and was then pressed by hand and failed twenty seconds later is the
     * ordinary sequence, and a minute of tolerance held that row for the half hour as if it had succeeded, telling
     * him to wait after a run that failed. The stamps above are milliseconds apart, so anything under the shortest
     * real failed run - a press, a settle, a rank - is safe.
     */
    const val SAME_RUN_MS = 5_000L

    /**
     * The hold for an event, from the row's own record rather than the day's word.
     *
     * [finishedAt] is when the event last finished cleanly and does not roll at midnight; [lastRunAt]
     * is when the app last handed it to a run. A finish at or after that stamp is the run he is being
     * held away from, and anything else - a failure, a stop, a run that never started - is not held
     * at all, which is the same answer the day-word version gave inside one day.
     */
    fun holdFor(finishedAt: Long, lastRunAt: Long): Long =
        if (isSameRun(finishedAt, lastRunAt)) AFTER_DONE_MS else AFTER_OTHER_MS

    /** Whether a finish and a last run are the same run, within [SAME_RUN_MS]. */
    fun isSameRun(finishedAt: Long, lastRunAt: Long): Boolean =
        finishedAt > 0 && finishedAt > lastRunAt - SAME_RUN_MS

    /**
     * A hold and the moment it is measured from.
     *
     * The moment is not [lastRunAt]: the half hour after a finish is measured from the finish, and a run's start can
     * be twenty-five minutes before it - so a queue that measured the duration from the start had already spent the
     * hold by the time the event ended, and walked straight back into the event it had just finished. A long run is
     * the normal case in an app that plays while he sleeps.
     */
    data class Held(val ms: Long, val from: Long)

    /** [holdFor] with its own starting moment: the finish when there is one, the last run otherwise. */
    fun held(finishedAt: Long, lastRunAt: Long): Held {
        val from = if (isSameRun(finishedAt, lastRunAt)) finishedAt else lastRunAt
        return Held(holdFor(finishedAt, lastRunAt), from)
    }

    /** The same number in whole minutes, for the line he reads. */
    fun minutes(ms: Long): Long = ms / 60_000L
}
