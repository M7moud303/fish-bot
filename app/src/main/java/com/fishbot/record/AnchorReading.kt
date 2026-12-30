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
     * Why a share was never measured, when the recorder knows: the two ask him to do different things.
     *
     * [NO_EARLIER_FRAME] is the first press of a session, and the answer is that there is nothing to
     * compare against - nothing to do. [NOTHING_OF_HIS] is a crop the app's own bubble sat over, and the
     * answer is to move the bubble off the control and teach again. One sentence for both sent him to
     * re-teach a step whose picture was fine, or left him with nothing to do about one that was not.
     */
    const val NO_EARLIER_FRAME = "first"
    const val NOTHING_OF_HIS = "bubble"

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

    /**
     * The gap the step carries: the span of the pair the mask was cut from, not the nearest pair.
     *
     * Two frames can be behind a press and the two things cut from them use different ones - the stillness
     * reading the nearest, the mask up to two, with the oldest deciding it - so the nearest gap can sit
     * comfortably under both of this app's bars while the mask was cut across two and a half seconds. The
     * number now answers about the wider of the two cuts. It can only go up: when the mask used no frame
     * further back than the nearest one, or no mask was built, the nearest gap stands.
     *
     * Pure, so the arithmetic that decides which pair the page's two bars are read against is checked
     * without a phone - the pictures behind it are not.
     */
    /**
     * The stamp of the oldest frame among the ones a mask was cut from.
     *
     * Its own function because the list arrives newest first - `before` is built from the ring's tail and
     * reversed - and taking the largest stamp there returns the *nearest* frame. That is what the first
     * version of this did: maskGapMs then answered cropTs minus the nearest stamp, which is the near gap
     * again, so the number could not move and the page kept saying nothing about a mask cut across 2.4s.
     * A test over maskGapMs alone never saw it, because the line feeding it was the bug.
     */
    fun oldestStamp(stamps: List<Long>): Long = stamps.minOrNull() ?: 0L

    fun maskGapMs(cropTs: Long, oldestAt: Long, nearestGapMs: Int): Int {
        if (cropTs <= 0L || oldestAt <= 0L || cropTs < oldestAt) return nearestGapMs
        return (cropTs - oldestAt).toInt().coerceAtLeast(nearestGapMs)
    }

    /** Whether the step is fragile: only a measured share under the bar makes it so. */
    fun fragile(share: Float, min: Float): Boolean = share >= 0f && share < min

    /**
     * The sentence under the step.
     *
     * [weakProof] is the proof score, which is about the picture being found at all - it is said before
     * anything about the still area, because a picture that is not on this screen has nothing to say about
     * which part of it moves.
     */
    fun note(
        share: Float,
        min: Float,
        weakProof: Boolean,
        presses: Int,
        unmeasured: String = ""
    ): String = when {
        // Two sentences, because they ask him to do two different things. The first press of a session
        // has nothing to compare against and there is nothing to fix; a crop the app's own bubble sat
        // over was never looked at, and the step comes back marked fragile with no picture - so he
        // re-teaches a step that was fine. Before this the second case could not reach here at all: the
        // recorder answered a hardcoded 0f for it, which reads as «الصورة بتتغير» about a picture nobody
        // measured.
        share < 0f && unmeasured == StepPicture.OWN_BUBBLE ->
            "الصورة فيها زرار بتاعنا — اتسجلت من غير صورة. حرّك البالونة بعيد عن الزرار وعلّم الخطوة تاني"
        share < 0f && unmeasured == StepPicture.OWN_PANEL ->
            "الصورة فيها اللوحة بتاعتنا — اتسجلت من غير صورة. اقفل اللوحة وعلّم الخطوة تاني"
        share < 0f && unmeasured == NOTHING_OF_HIS ->
            "الجزء الثابت: ماتقاسش — البوت كان مغطي الزرار، شيله من عليه وعلّم تاني"
        share < 0f -> "الجزء الثابت: ماتقاسش — أول ضغطة في التسجيل"
        weakProof -> "الصورة دي مش لاقية نفسها على الشاشة اللي اتعلّمت منها — علّم الخطوة تاني"
        // The share and the bar, both on the line. «هشة» is a word he has to guess at, and a step kept
        // at 66% of a picture is a step that misses on a run: saying how far under the bar it came is
        // the difference between a sentence he can act on and one he scrolls past.
        share < min -> "الجزء الثابت " + (share * 100).toInt() + "% من الصورة — أقل من " +
            (min * 100).toInt() + "%، يعني الخطوة دي مش هتتعرف في التشغيل. علّمها تاني واللعبة واقفة"
        share >= 0.85f -> "الجزء الثابت: الصورة كلها تقريبًا"
        presses > 1 -> "الجزء الثابت: ${(share * 100).toInt()}% — اتدمجت ${presses - 1} ضغطة"
        else -> "الجزء الثابت: ${(share * 100).toInt()}% من الصورة"
    }
}
