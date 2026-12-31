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

    /**
     * The least evidence a floor is built from.
     *
     * One idle pair is not a measurement of the screen. A transition or a load is 200-765 on this scale, and the
     * floor is that times [FACTOR], so a single sample taken while the game was changing raised the bar above every
     * press that followed: each one read as "changed nothing", the ladder pressed again and waited, and the run
     * stopped after DEAD_TAPS_TO_STOP saying the press changed nothing while it was working. That is the failure he
     * is running to test, so below this many samples the answer is [FIXED] - the direction that cannot refuse a
     * press that worked.
     *
     * The run's own clock is reset at its start, and a sample is only taken when more than IDLE_GAP_MS has passed
     * since the last dispatch, so the first press of a run always lands before this many are in: the first press of
     * every run is judged by the fixed floor, deliberately.
     */
    private const val MIN_SAMPLES = 8

    private val recent = ArrayDeque<Int>()

    /**
     * One idle pair: the largest cell difference between two frames where nothing was tapped.
     *
     * [spacingMs] is how far apart the two frames were, and [runGapMs] is how far apart the frames of
     * the run that will be judged are. A sample is only evidence about the screen when the two match:
     * an animation read across two frames a second apart is not what the comparison sees between the
     * frame before a tap and the frame after it, which is a few hundred milliseconds. A sample whose
     * spacing does not match is dropped, and dropping one costs nothing - a floor with no samples is
     * the fixed one, which is the direction that cannot let a dead tap through.
     *
     * Zero means "not known" on either side, and an unknown spacing is not a reason to throw a sample
     * away: the caller only omits it where there is nothing to compare against.
     */
    @Synchronized
    fun observe(maxCellDiff: Int, spacingMs: Long = 0L, runGapMs: Long = 0L) {
        if (maxCellDiff < 0) return
        if (spacingMs > 0L && runGapMs > 0L) {
            // Half as slow to less than double: the frame the tap is judged against is the same
            // screen a moment later, not the same screen a second later.
            val low = runGapMs * 6 / 10
            val high = runGapMs * 7 / 4
            if (spacingMs < low || spacingMs > high) return
        }
        recent.addLast(maxCellDiff)
        while (recent.size > SAMPLES) recent.removeFirst()
    }

    /**
     * The threshold to compare against: never below [FIXED], never below the measured noise - and the fixed floor
     * until there is enough evidence to measure one at all.
     */
    @Synchronized
    fun threshold(): Int {
        if (recent.size < MIN_SAMPLES) return FIXED
        var total = 0L
        for (v in recent) total += v
        val mean = total.toDouble() / recent.size
        val learned = (mean * FACTOR).toInt()
        return if (learned > FIXED) learned else FIXED
    }

    /** What has been learned, for the log and for tests. Zero samples reads as the fixed floor. */
    @Synchronized
    fun sampleCount(): Int = recent.size

    /**
     * Whether [threshold] is a measurement or the fixed floor standing in for one.
     *
     * Below [MIN_SAMPLES] the answer is [FIXED] by construction, and a log that printed only the number could not
     * tell a quiet screen that measured 26 from a run whose first presses were judged by the constant. The press line
     * writes the number only when this is true, and says nothing when it is not.
     */
    @Synchronized
    fun measured(): Boolean = recent.size >= MIN_SAMPLES

    @Synchronized
    fun reset() = recent.clear()
}
