package com.fishbot.record

/**
 * Which sizes a step's picture is looked for at, once the step knows the size it was cut at.
 *
 * A picture cropped from a known frame is found at that size, and the five guesses for another
 * phone's size are dead weight on every look after that. So the recorded size goes first, and a hit
 * there ends the search for the step - but only a hit at that size counts. A hit from one of the
 * guesses is the opposite evidence: it says the recorded size is wrong, which is exactly when the
 * guesses must keep running.
 *
 * The arithmetic lives here, apart from the runner, so both halves can be tested without a screen:
 * [foundAtRecorded] reads the winner, and [fullSearch] decides whether the guesses run on this look.
 */
object SizeChoice {

    /** How far a winner's multiple may be from the recorded size and still count as that size. */
    const val TOLERANCE = 0.01f

    /**
     * Did the recorded size find the step, or did something else?
     *
     * [recorded] is the multiple the step's own frame width asks for, or 0 when the step carries no
     * size at all - in which case nothing was recorded and nothing can have found it.
     */
    fun foundAtRecorded(recorded: Float, winner: Float): Boolean {
        if (recorded <= 0f || winner <= 0f) return false
        return kotlin.math.abs(winner - recorded) < TOLERANCE
    }

    /**
     * Whether this look should also try the guessed sizes.
     *
     * A step whose recorded size has found it does not need them: the picture is where the size says
     * it is. Every other step keeps the ordinary budget - the first look, every fourth, and every
     * look once half the step's time is gone - so a step whose recorded size is wrong still gets the
     * guesses, and does not pay for seven sizes on every frame while it waits.
     */
    fun fullSearch(recordedSizeFound: Boolean, stepFrames: Int, elapsedMs: Long, timeoutMs: Long): Boolean {
        if (recordedSizeFound) return false
        return SearchBudget.fullSearch(stepFrames, elapsedMs, timeoutMs)
    }
}
