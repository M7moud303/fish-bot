package com.fishbot.record

/**
 * How long a run has been played, in one place.
 *
 * A run's age is not the wall time since it started: the minutes the phone spent in a call, on
 * another app or on the lock screen are not minutes the bot played. The budget and the ceiling
 * subtracted that time and the number the card showed did not, so a run that played fifteen minutes
 * and sat through a ten-minute call was reported as twenty-five - the one number he uses to judge
 * whether the run is slow.
 */
object RunClock {

    /**
     * The longest a run may play, as one number.
     *
     * It was private to the runner, where it is the watchdog's ceiling. The report's minutes needed the
     * same ceiling for the runs the process did not outlive - a clock changed by hand must not add a
     * week to one run - and two copies of it would drift.
     */
    const val RUN_CEILING_MS = 10 * 60_000L

    /**
     * [now] and [startedAt] are on the run's own monotonic clock, and [awayMs] is the time the world
     * was away, already accumulated by the runner. A run that has not started, or a stamp from before
     * it, is zero rather than a negative age.
     */
    fun playedMs(now: Long, startedAt: Long, awayMs: Long): Long {
        if (startedAt <= 0L || now <= startedAt) return 0L
        return (now - startedAt - awayMs.coerceAtLeast(0L)).coerceAtLeast(0L)
    }
}
