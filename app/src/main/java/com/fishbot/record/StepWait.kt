package com.fishbot.record

/**
 * How long the run has been waiting for the step it is on.
 *
 * The runner knows something nothing upstream of it knows: that it is looking for a picture that is
 * not on the screen yet. That is the difference between a bot that is working and a bot that is only
 * watching, and it is the state a capture throttle would have to be decided on - a frame every 200ms
 * is right while nothing is being waited for and expensive while a step is about to appear.
 *
 * So the wait is kept here, with one rule that matters: [begin] is idempotent. Called on every frame
 * that misses - which is every frame while the step is missing - a counter that restarted each time
 * would always read one frame and could never answer "how long has this been going on".
 */
class StepWait {

    /** When the current wait began, or 0 when the run is not waiting for a step. */
    @Volatile
    var since: Long = 0L
        private set

    val waiting: Boolean get() = since != 0L

    /** Starts a wait if one is not already running, and does nothing if one is. */
    fun begin(now: Long) {
        if (since == 0L) since = now
    }

    /** The step was found, or the run moved on: there is nothing to wait for any more. */
    fun end() {
        since = 0L
    }

    /** How long the current wait has lasted, or 0 when nothing is being waited for. */
    fun ms(now: Long): Long {
        val started = since
        if (started == 0L) return 0L
        val d = now - started
        return if (d > 0L) d else 0L
    }
}
