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
 */
internal fun pressAskedLine(asked: Int, left: Int): String =
    if (asked <= 0) "" else "طلبت $asked دوسة · طلع منهم ${left.coerceAtLeast(0)}"
