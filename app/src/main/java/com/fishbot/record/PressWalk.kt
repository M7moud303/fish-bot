package com.fishbot.record

/** What a press's answer should do to the place the run has already moved to. */
internal enum class PressWalk {
    /** No answer for this press yet: the advance stands for now, and is judged when one arrives. */
    HOLD,

    /** The press was cancelled and nothing else has moved the run on: go back to the step it left. */
    STEP_BACK,

    /** The press landed, or the run has already moved on without it: leave the advance alone. */
    KEEP
}

/**
 * The decision, from the facts alone.
 *
 * A press advances a non-repeat step immediately - the run cannot wait for the phone to answer before
 * it knows where it is - and the answer arrives afterwards. When it says cancelled, the game never saw
 * the press: the run is standing on the next step, that step's picture is not on the screen, and its
 * timeout is charged to a row that did nothing wrong. This is the third layer of the same defect:
 * cancelled-press-unchecked stopped it being written as a press that changed nothing,
 * cancelled-press-not-counted stopped it counting as a press the run made, and this is the path it
 * still walked.
 *
 * Back only when every one of these holds, because unwinding a run is worse than leaving one step
 * ahead of itself:
 *  - the answer belongs to this press ([answered]);
 *  - it says cancelled ([cancelled]);
 *  - this press is what advanced the run ([advancedByThisPress] - false for a repeat step, for a press
 *    in an event the run has since left, and for a press whose advance has already been undone);
 *  - the step it advanced to has not appeared ([nextStepMatched] - if it did, the press landed and the
 *    answer is about something else);
 *  - no press has happened since ([anotherPressSince] - a later press owns the run's place now).
 *
 * Pure, so the table is the test: no frame, no service, no phone.
 */
internal fun pressWalk(
    answered: Boolean,
    cancelled: Boolean,
    advancedByThisPress: Boolean,
    nextStepMatched: Boolean,
    anotherPressSince: Boolean
): PressWalk = when {
    !answered -> PressWalk.HOLD
    !cancelled -> PressWalk.KEEP
    !advancedByThisPress -> PressWalk.KEEP
    nextStepMatched -> PressWalk.KEEP
    anotherPressSince -> PressWalk.KEEP
    else -> PressWalk.STEP_BACK
}
