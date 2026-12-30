package com.fishbot.record

/**
 * What a stopped run asked for, and how much of it left the app.
 *
 * Two counts the app already keeps: the presses the run asked for, and the gestures actually handed
 * to Android at the one dispatch site. Nothing compared them, so the log of a run that pressed and
 * dispatched nothing reads exactly like the log of a run that pressed and changed nothing - and that
 * is the question the log is opened to answer.
 *
 * Empty when the run asked for nothing: a monitor run and a run that never found its step have no
 * press to explain, and a line of zeroes on every stop is noise on the one line a person reads.
 *
 * The second number is counted at the dispatch site, so the two disagreeing is the one fact that says
 * a press was counted and no gesture reached Android. A negative difference cannot happen; clamped
 * rather than printed, because a counter that moved backwards is not something to show him.
 *
 * [cancelled] is the third fact and it is not a difference: a gesture Android took and the phone then
 * cancelled is on the second side and off the count of presses the run made, so without it the line
 * could read "asked 9, left 10" on a run where one press was abandoned. Printed only when there is
 * one, so an ordinary run's line keeps its shape.
 */
/**
 * The run's press counts, in one place, so the third number can actually move.
 *
 * askedPresses and pressesTotal were two ints incremented at the same two sites and only one of them was
 * ever decremented, so cancelledOf(asked, made) was zero on every run and the third number never printed -
 * and the seam that carries cancelled= said 0 even when the phone cancelled a press. The test could not see
 * it either, because it fed pressAskedLine numbers it made up. A tally that owns both sides is the shape
 * where a press and a cancellation have to be able to disagree.
 *
 * Run-level: never reset per event, because the press line is said once per run.
 */
internal class PressTally {
    var asked: Int = 0
        private set
    var made: Int = 0
        private set

    /** A press the run asked for; [made] is the same press until the phone cancels it. */
    fun press() {
        asked++
        made++
    }

    /** The phone abandoned a press it had already taken: it was asked for, and it was not made. */
    fun cancelled() {
        made = (made - 1).coerceAtLeast(0)
    }

    val cancelledCount: Int get() = (asked - made).coerceAtLeast(0)
}

/**
 * Presses the run asked for that the phone then cancelled.
 *
 * Both sides must be run-level: the asked count is never reset, and neither is [made] - the run's own
 * count across every event, not the event's. The event's count is reset when an event ends, and subtracting
 * that from a run-level asked printed the earlier events' presses as cancellations.
 */
internal fun cancelledOf(asked: Int, made: Int): Int = (asked - made).coerceAtLeast(0)

internal fun pressAskedLine(asked: Int, left: Int, cancelled: Int = 0): String = when {
    asked <= 0 -> ""
    // The third number only when there is one: a run whose presses all landed reads exactly as it did
    // before, and a run where the phone abandoned some says so instead of leaving the reader to wonder
    // why ten went out and nine were counted.
    cancelled <= 0 -> "طلبت $asked دوسة · طلع منهم ${left.coerceAtLeast(0)}"
    else -> "طلبت $asked دوسة · طلع منهم ${left.coerceAtLeast(0)} · اتلغت $cancelled"
}
