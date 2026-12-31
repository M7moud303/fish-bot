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

    /**
     * The moment this step's budget runs out.
     *
     * The teach stores `waitedMs + 8s` as the step's timeout, so the pause is already inside the budget - and
     * [startsAt] also waits that pause before the clock starts. Granting the whole timeout after the pause counted
     * the pause twice: a step taught with a 6s pause held the run for 20s from the previous tap (6s of waiting plus
     * a 14s budget) while its own doc, the row's caption and the ledger's waited= all said 14, and a 52s pause
     * reached 112s - past the minute the store's own ceiling promises.
     *
     * So the deadline is measured from the tap that started the pause. It is measured from the clock's own start
     * only when there was no pause left to wait, which is a step reached long after the last tap: it has already
     * waited.
     */
    fun deadlineOf(
        startedAt: Long,
        lastTapAt: Long,
        waitedMs: Int,
        timeoutMs: Long,
        pauseInside: Boolean
    ): Long {
        val from = budgetStart(startedAt, lastTapAt, waitedMs, pauseInside)
        return if (from > 0L) from + timeoutMs else 0L
    }

    /**
     * The moment the budget is measured from, and the one number every reader of it has to use.
     *
     * The deadline and the half-time that opens the full size search are two halves of one budget: read from different
     * moments they disagree by exactly the pause - a 6s pause with a 14s budget opened the full search one second
     * before the step died, and an 8s pause never opened it at all.
     */
    fun budgetStart(startedAt: Long, lastTapAt: Long, waitedMs: Int, pauseInside: Boolean): Long {
        if (startedAt <= 0L) return 0L
        // The pause was still ahead when the step was reached exactly when the clock starts at its end. A step reached
        // after it has already waited, so its budget starts at the clock's own start.
        val waited = waitedMs > 0 && lastTapAt > 0L && startedAt == lastTapAt + waitedMs
        // [pauseInside] is whether the budget itself contains the pause. The taught number does - the teach stores
        // waited + 8s - and so does a learned one, because the learner takes its target from the ledger's waited=,
        // which is written on this same budget clock. His own number does not: the dialog asks for the time the step is
        // given to appear, which is search time. [com.fishbot.learn.WaitBudget.pauseInsideBudget] is the one place that
        // decides it. Measured on the wrong base the pause came out twice, and at the floor it gave a guaranteed
        // timeout on a row that was fine.
        return if (pauseInside && waited) lastTapAt else startedAt
    }

    /** True once the budget [deadlineOf] named has run out. Zero is a clock that never started. */
    fun expiredAt(now: Long, deadline: Long): Boolean = deadline > 0L && now >= deadline
}
