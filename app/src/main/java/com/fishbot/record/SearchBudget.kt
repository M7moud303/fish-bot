package com.fishbot.record

/**
 * How much of the search a single frame is worth.
 *
 * A step's picture is looked for at up to seven sizes every frame: its own, the size the app knows it
 * really is, and five guesses for the day it was taught on another phone. Those guesses are the
 * expensive half - each is a full walk of the screen - and they are needed rarely: a picture taught on
 * this phone is found at its own size, and a picture whose real size the app knows is found at that
 * one.
 *
 * So the guesses are made on the first look of a step, on every fourth look after it, and on every
 * look once half the step's time is gone. The size the app knows, and the picture's own size, are
 * tried on every single look: those are the two that find a working step, and they are never skipped.
 *
 * What this cannot do is make the bot press the wrong thing. A scale is another size of the same
 * picture, so every route still has to clear the step's threshold and the colour check; skipping one
 * can only find a step later, or time out where a full search would have found it. The escalation at
 * half the timeout is what keeps the second of those from happening on a slow phone.
 *
 * The count is the step's own - it resets when the step changes or a press is made - so a constraint
 * never outlives the frame it was decided on.
 */
object SearchBudget {

    /** How often, in looks at one step, the guessed sizes are tried as well. */
    const val EVERY = 4

    /** True when this look should try every size, not only the two that find a working step. */
    fun fullSearch(stepFrames: Int, elapsedMs: Long, timeoutMs: Long): Boolean {
        // The first look of a step is never cheap: a step that works must not be delayed by a frame
        // that happened to be a cheap one.
        if (stepFrames <= 1) return true
        if (EVERY > 0 && stepFrames % EVERY == 0) return true
        // Half the step's time gone and still nothing: stop being cheap, or a phone that needs
        // another size times out on a step it could have found.
        return timeoutMs > 0 && elapsedMs * 2 >= timeoutMs
    }
}
