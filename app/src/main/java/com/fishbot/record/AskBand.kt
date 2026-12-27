package com.fishbot.record

/**
 * The band where the app should stop and ask instead of pressing.
 *
 * A step is normally a yes or a no: its picture is on the screen at its own threshold, or it is not.
 * There is a third answer between the two, and it is the dangerous one - the best placement on the
 * frame scored well enough to be the control and not well enough to be sure. A tap there may land on
 * the right control, and it may land on whatever is drawn next to it. A tap that happens to work
 * teaches the app the wrong thing, which is worse than a run that stops and asks.
 *
 * The band is where the app has to answer "I am not sure", and it is deliberately narrow in both
 * directions:
 *
 *  - under [FLOOR] the placement is not distinguishable from what a probe finds on any screen, so it is
 *    a miss like any other and no question is worth asking;
 *  - at or above the step's own threshold the step matches and nothing is in doubt.
 *
 * And it only asks when the placement is where the step was taught ([NEAR] of the frame). A band score
 * somewhere else on the screen is the app looking at something that is not this step, and asking about
 * it would stop runs for nothing.
 *
 * This is the decision alone, with no StopWhy and no screen: the runner calls it and decides what to do,
 * so it can be proved without a phone.
 */
object AskBand {

    /**
     * The lowest score that can still be the control.
     *
     * It sits at 0.70 because of two numbers this app has already measured: a shipped picture after a
     * reskin scored 0.53 to 0.59, and a step needs 0.86 to run. Below 0.70 a placement is not
     * distinguishable from noise; between 0.70 and the threshold it is the control, seen through
     * something.
     */
    const val FLOOR = 0.70

    /** How far from where the step was taught a placement may be and still be that step. */
    const val NEAR = 0.10f

    /**
     * True when this look is the middle band: the control, close, in the place it was taught.
     *
     * [fx] and [fy] are the best placement's centre as a fraction of the frame, and [taughtX]/[taughtY]
     * the same for where the step was taught. A step with no taught position ([hasTaught] false) is
     * never asked about: without a position there is no way to tell the control from the noise, and the
     * honest answer is the ordinary miss.
     */
    fun unsure(
        nearScore: Double,
        threshold: Double,
        fx: Float,
        fy: Float,
        taughtX: Float,
        taughtY: Float,
        hasTaught: Boolean
    ): Boolean {
        if (!hasTaught) return false
        if (nearScore < FLOOR) return false
        if (nearScore >= threshold) return false
        if (kotlin.math.abs(fx - taughtX) > NEAR) return false
        if (kotlin.math.abs(fy - taughtY) > NEAR) return false
        return true
    }
}
