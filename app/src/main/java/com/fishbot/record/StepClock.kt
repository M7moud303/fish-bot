package com.fishbot.record

/**
 * When a step's own clock starts, and when it has run out.
 *
 * A step used to be held to one flat timeout from the frame it was first looked at, whatever the
 * screen behind it was doing. Two things went wrong with that. A step behind a slow load could never
 * replay: the game took longer than the constant to draw the next screen, so the step timed out on a
 * screen that was still arriving, and STEP_TIMEOUT blamed the event. And a run started on the wrong
 * screen idled the full constant on every step before it stopped.
 *
 * The teach already knows how long that screen takes: it recorded the pause he left between the
 * previous tap landing and his own press. So a step waits that pause out before its clock starts, and
 * the miss it saw during the pause is not a miss against the step - the screen was still loading, and
 * nothing about it has been learned yet.
 *
 * The arithmetic lives here, apart from the runner, so the two numbers the run acts on can be tested
 * without a screen: [startsAt] says when the clock begins, [expired] says when it has run out.
 */
object StepClock {

    /**
     * The moment this step's clock starts.
     *
     * [lastTapAt] is when the previous tap landed, 0 on the first step of an event or after the run
     * has just started, where there is nothing to wait for. A step with no recorded pause, and a
     * teach from before pauses were recorded, both start at once - the old behaviour, exactly.
     */
    fun startsAt(now: Long, lastTapAt: Long, waitedMs: Int): Long {
        if (waitedMs <= 0 || lastTapAt <= 0L) return now
        val pauseEnds = lastTapAt + waitedMs
        // Never earlier than now: a step reached long after the last tap has already waited.
        return if (pauseEnds > now) pauseEnds else now
    }

    /**
     * How long this step's own clock has been running, which is 0 while the pause is still passing.
     * Negative time is not a number to put on a ledger line.
     */
    fun elapsed(now: Long, startedAt: Long): Long {
        if (startedAt <= 0L) return 0L
        val d = now - startedAt
        return if (d > 0L) d else 0L
    }

    /** True once the step's own timeout has run out. A clock that has not started never expires. */
    fun expired(now: Long, startedAt: Long, timeoutMs: Long): Boolean {
        if (startedAt <= 0L) return false
        return elapsed(now, startedAt) >= timeoutMs
    }
}
