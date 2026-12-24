package com.fishbot.capture

/**
 * How much a screen changes on its own, so a tap is judged against the screen and not against a
 * number someone picked.
 *
 * The screen-diff comparison uses a fixed threshold of 26 out of 765. Its own comments admit both
 * ways that goes wrong: a game that redraws water or animates a background clears the threshold with
 * nothing happening, and a small button on a busy screen does not clear it while being pressed.
 *
 * So the floor is measured: while nothing is being tapped, consecutive frames are compared cell by
 * cell and the largest cell difference seen is what "nothing happened" looks like on this game, on
 * this phone, right now. The threshold becomes that floor times a factor set by hand.
 *
 * THE DIRECTION IS THE WHOLE POINT. The floor decides "did that tap change anything", and a change
 * is what keeps a run going. A floor that is too low turns a dead tap into a success and the run
 * carries on against a screen that never moved; a floor that is too high stops a run that was fine,
 * which costs one step and is obvious. So a learned value may only RAISE the threshold, never lower
 * it: [threshold] returns the larger of the fixed value and the measured one. No amount of quiet
 * frames can ever make the bot accept a tap it would have refused before.
 */
object NoiseFloor {

    /** The fixed threshold the comparison shipped with, and the floor under the floor. */
    const val FIXED = 26

    /** How many times the measured noise a change has to be to count as a change. Set by hand. */
    private const val FACTOR = 3.0

    /** Enough samples to see a slow animation, few enough to follow a scene that changes. */
    private const val SAMPLES = 40

    private val recent = ArrayDeque<Int>()

    /** One idle pair: the largest cell difference between two frames where nothing was tapped. */
    @Synchronized
    fun observe(maxCellDiff: Int) {
        if (maxCellDiff < 0) return
        recent.addLast(maxCellDiff)
        while (recent.size > SAMPLES) recent.removeFirst()
    }

    /** The threshold to compare against: never below [FIXED], never below the measured noise. */
    @Synchronized
    fun threshold(): Int {
        if (recent.isEmpty()) return FIXED
        var total = 0L
        for (v in recent) total += v
        val mean = total.toDouble() / recent.size
        val learned = (mean * FACTOR).toInt()
        return if (learned > FIXED) learned else FIXED
    }

    /** What has been learned, for the log and for tests. Zero samples reads as the fixed floor. */
    @Synchronized
    fun sampleCount(): Int = recent.size

    @Synchronized
    fun reset() = recent.clear()
}
