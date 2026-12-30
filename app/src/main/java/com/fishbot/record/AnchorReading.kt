package com.fishbot.record

/**
 * What a press's still area means, when it was measured and when it was not.
 *
 * The first press of a session has no earlier frame to compare against, so nothing is known about what
 * moves under the finger. That used to be written as `1f` - the most confident reading there is - and the
 * page said «الصورة كلها تقريبًا» about a picture nobody had looked at twice, while the step got a full mask
 * it had not earned.
 *
 * `-1f` is the app's word for "not measured". It is not a low reading: it makes no step fragile, because
 * fragile is a claim that the control moves, and this press says only that the app did not look.
 */
object AnchorReading {

    /** The share that was never measured. */
    const val UNMEASURED = -1f

    /**
     * A spacing wide enough that a periodic animation can be at the same phase twice, in milliseconds.
     *
     * One constant for the two things cut from one pair of frames - the stillness reading and the mask that
     * says which pixels of the picture may be ignored. A coin flip, a shimmer or a ticking counter turns
     * over well inside half a second, so two pictures more than half a second apart can both show it over
     * the button and read as still; a mask built across that gap believes a "still" it cannot support.
     *
     * It is a bound, not a measurement: the distribution that would put it where it belongs is what
     * stableGapMs is collecting.
     */
    const val WIDE_GAP_MS = 500

    /**
     * A spacing past which a mask's "stayed still" is not worth much, in milliseconds.
     *
     * Its own number, and deliberately much wider than [WIDE_GAP_MS], because the two are used for opposite
     * things. The stillness reading decides whether a step takes the one-frame path, and the safe answer
     * there is to distrust a wide pair. The mask decides which pixels the matcher may ignore, and taking it
     * away costs recall on a phone that captures about a frame a second: a counter or a shimmer inside the
     * button is compared again and the step misses on a screen where the control is right there - «البوت مش
     * بيدوس», the thing he has been chasing all day. So a mask is still built across a wide pair, and the
     * step says it was.
     *
     * 1500ms is the runner's own frame-gap ceiling (FlowRunner.frameGapMs): a pair further apart than that
     * is not one screen even during a run, and the app already treats a frame slower than 600ms
     * (slowGapMs) as slow. Anything inside this bound is a pair the app would still act on.
     */
    const val MASK_WIDE_GAP_MS = 1_500

    /** What a press's still area is: the measured share, or [UNMEASURED]. */
    fun stable(measured: Float?): Float = measured ?: UNMEASURED

    /** Whether the step is fragile: only a measured share under the bar makes it so. */
    fun fragile(share: Float, min: Float): Boolean = share >= 0f && share < min

    /**
     * The sentence under the step.
     *
     * [weakProof] is the proof score, which is about the picture being found at all - it is said before
     * anything about the still area, because a picture that is not on this screen has nothing to say about
     * which part of it moves.
     */
    fun note(share: Float, min: Float, weakProof: Boolean, presses: Int): String = when {
        share < 0f -> "الجزء الثابت: ماتقاسش — أول ضغطة في التسجيل"
        weakProof -> "الصورة دي مش لاقية نفسها على الشاشة اللي اتعلّمت منها — علّم الخطوة تاني"
        share < min -> "الجزء اللي دُس عليه بيتغير — خطوة هشة"
        share >= 0.85f -> "الجزء الثابت: الصورة كلها تقريبًا"
        presses > 1 -> "الجزء الثابت: ${(share * 100).toInt()}% — اتدمجت ${presses - 1} ضغطة"
        else -> "الجزء الثابت: ${(share * 100).toInt()}% من الصورة"
    }
}
