package com.fishbot.record

import android.os.SystemClock

/**
 * The three clocks, and which question each one answers.
 *
 * The rule, stated once so no reader has to work it out from the call site:
 *
 *  - a **duration** comes from elapsed time: how long a step has been running, how long a press took to
 *    show, how long a run has played. [elapsedMs] is that clock. It cannot jump when the phone's time
 *    changes and it keeps counting across a sleep, which is what a duration means.
 *  - a **timestamp** comes from wall time: the moment a line was written, read by a person the next day.
 *    [wallMs] is that clock.
 *  - a **frame difference** comes from the monotonic counter the frames are stamped with. [frameNs] is
 *    that clock, and it is only ever subtracted from another frame stamp.
 *
 * Two clocks answering one question is how a line ends up written with a number it cannot be compared to:
 * the step's own clock ran on elapsed time while the ledger stamped the same decision with wall time, so a
 * day's effect lines mixed two bases and a difference between two of them was meaningless. One decision
 * takes one clock, and this object is where that is decided.
 */
object Clocks {

    /** A duration. Never a timestamp, and never mixed with one. */
    fun elapsedMs(): Long = SystemClock.elapsedRealtime()

    /** A timestamp, for a line a person reads later. */
    fun wallMs(): Long = System.currentTimeMillis()

    /** The monotonic counter the frames carry: only frame stamps may be subtracted from it. */
    fun frameNs(): Long = System.nanoTime()
}
