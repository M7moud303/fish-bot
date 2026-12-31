package com.fishbot.record

/**
 * Who a timed-out step's failure belongs to.
 *
 * A step that ran out of its budget can have failed two ways: its picture is not on the screen, or the
 * phone was not producing frames fast enough to see it. The two stops that follow are opposites - one
 * sends him to open the event and look at the step, the other tells him to close other apps - so the
 * question is asked in one place and answered by two measurements that must agree.
 *
 * They are read as an AND. As an OR, a phone that renders about a frame a second made the second test
 * true on every look of every run: the look count never decided, every timed-out step was blamed on the
 * phone, and the branch returned before the step's record was folded and before its near score was
 * probed - so on that phone no timed-out step ever taught the matcher anything.
 *
 * A budget that really did expire after two or three looks, with a slow median behind it, still says the
 * phone was too slow. A step that got its looks over a grown budget and still did not match is a picture
 * that is not there, and the stop that names it is the one he can act on.
 */
object TimeoutBlame {

    /** How many looks a step needs before its failure can be blamed on the step rather than the phone. */
    const val MIN_LOOKS = 3

    /** The median gap between frames above which the app is not keeping up with the screen. */
    const val SLOW_GAP_MS = 600L

    /** True only when both measurements agree that the phone, not the step, is what failed. */
    fun phoneAtFault(looks: Int, medianGapMs: Long): Boolean =
        looks < MIN_LOOKS && medianGapMs > SLOW_GAP_MS
}
