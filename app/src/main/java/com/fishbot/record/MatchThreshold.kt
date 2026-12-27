package com.fishbot.record

/**
 * The one number that decides whether a step's picture is on the screen.
 *
 * It was written out as a literal in seven places - the step default, every parse default, the two
 * checks the runner makes before it plays anything - which means seven chances to drift and no
 * place to change it. It is not the guard's threshold and it is not the account identity's: those
 * answer different questions and are allowed to differ (a guard refuses on a lower score on
 * purpose, because a false refusal costs one tap).
 */
object MatchThreshold {

    /** What a step's picture has to score to count as found. */
    const val STEP = 0.86

    /**
     * The number a step may actually run at, given whatever its row holds.
     *
     * Every place that reads a stored threshold used to accept anything in 0.5..0.99, so a row
     * written below what he taught - by an older build, by a hand edit, by a bug - ran below it. The
     * measurement that matters: after a reskin a shipped picture scored 0.53 to 0.59, and at 0.5 the
     * bot matched a different item and clicked it. A stored number under his is not a decision he
     * made, and the picture that stopped matching is a picture to replace, not a line to lower.
     *
     * So the floor is here, at the read, and not only in the proposal path: whatever the file says,
     * a step runs at his number or above it.
     */
    fun taught(stored: Double): Double = if (stored < STEP) STEP else stored.coerceAtMost(0.99)

    /**
     * How much of the winning placement's colour has to agree with the picture.
     *
     * The brightness score cannot see a red item and a green one of the same brightness: they score
     * 1.0 against each other, and the winner is decided by position. This is the second number, read
     * only on the placement the first one chose. 0.55 refuses a recoloured item and passes a global
     * tint, a shadow and a change of brightness; if it ever refuses a step that works, 0.40 is the
     * next stop, which is why it lives here with the other dials rather than in the matcher.
     */
    const val CHROMA = 0.55

    /**
     * How far above its own threshold a match has to score before one frame is enough to press on.
     *
     * The app's own measured band: after a reskin the shipped pictures scored 0.53 to 0.59, and at 0.5
     * the matcher matched a different item. Six hundredths above the step's line is far enough that an
     * animation crossing the control does not reach it, and close enough that a step which really does
     * sit at its threshold is not held on every look.
     */
    const val MARGIN = 0.06

    /**
     * How far a marginal match's centre may move between two looks, as a share of the capture's width.
     *
     * Two per cent is a few pixels on his screen: the same control found twice lands within it, and a
     * different item a thumb away does not.
     */
    const val SETTLE_SHARE = 0.02

    /**
     * The floor a picture has to reach to count as "this screen is the game's own" in a census.
     *
     * Below it a placement is not the control at all - the same band the recut and the repair use - so a
     * picture that scores above it is a screen the app recognises even when the step it wanted is missing.
     */
    const val CENSUS = 0.45

    /**
     * How close two recognitions may be before the scan refuses to choose between them.
     *
     * The same band the recut and the repair use. Two entry pictures that score within five hundredths of
     * each other on one screen are not being told apart by the comparison, and playing the first in list
     * order would play the wrong event - the guard that catches a wrong selection fires after the tap,
     * inside the wrong event. A refusal to choose costs one scan; a wrong choice costs a whole event.
     */
    const val TIE = 0.05

    /**
     * How much a step's own region has to change before its press is called effective, as a share of full
     * brightness.
     *
     * Eight per cent is a page opening, a control disappearing or being replaced. It is deliberately above
     * the flicker of a coin animation over one control - a press that only made something shimmer has not
     * been shown to have done anything - and it is the dial to move if a declared step keeps reading
     * unchanged on a screen that really did change.
     */
    const val EFFECT = 0.08

    /**
     * How long after a press the region is first looked at.
     *
     * The press has to reach the game and the game has to draw: a look in the same frame gap reads the
     * screen the finger was still on and calls every press unchanged.
     */
    const val EFFECT_SETTLE_MS = 300L

    /**
     * How long the region is watched before a press is written down as unchanged.
     *
     * Two and a half seconds covers a slow phone drawing a page. The answer when it runs out is
     * «unchanged», which is recorded and does not stop the run: the press may have acted somewhere the
     * app cannot see, and a wrong stop costs more than a line nobody acts on yet.
     */
    const val EFFECT_WINDOW_MS = 2_500L

    /** How far apart two looks may be and still count as consecutive: about two frame gaps. */
    const val AGREEMENT_MS = 600L

    /**
     * How many marginal looks in a row are accepted before the wait is called long enough.
     *
     * The escape hatch: a step whose true score sits in the marginal band on animating art would
     * otherwise wait for ever. Three looks is roughly 600ms at this app's frame rate, which a player
     * does not notice and a coin animation cannot fake three times.
     */
    const val ESCAPE_LOOKS = 3

    /** [SETTLE_SHARE] in the capture's own pixels, never less than one. */
    fun settlePx(captureWidth: Int): Int = (captureWidth * SETTLE_SHARE).toInt().coerceAtLeast(1)

    /**
     * How still the thing he pressed has to have been, at teach time, for one frame to be enough.
     *
     * EventRecorder measures this while he teaches and marks a step fragile below its own STABLE_MIN,
     * which is 0.45 and private to that file. This is the same number, kept here because this file owns
     * the numbers the matcher decides with - and if that one ever moves, this one moves with it.
     *
     * It matters because a confident score says nothing about a moving screen: the events list is a
     * column of row pictures, and a fling moves a row several hundred pixels between two frames, so a
     * 0.97 on a sliding control is confidently wrong. A step he taught while the thing was moving is
     * exactly the step that has to be seen twice before it is pressed.
     */
    const val FRAGILE_BELOW = 0.45f
}

/**
 * One look at the screen, as the two-frame rule needs it.
 *
 * The score, where the placement's centre was, the size that found it and when - which is exactly
 * what "did the look before this one see the same thing" needs, and nothing else.
 */
internal data class Seen(
    val score: Double,
    val centreX: Int,
    val centreY: Int,
    val scale: Int,
    val atMs: Long
)

/**
 * May this look be pressed on, or is one more look owed first?
 *
 * The app decided from one frame, and at three to five looks a second one frame is a weak sample: a
 * coin animation flying over a button, a fish passing in front of the control, a popup fading in on
 * the same spot, or a screen still settling after a transition can each put a single frame above the
 * line, and the touch left on that frame. Afterwards the app could tell him the tap was wrong; this is
 * the part that stops it.
 *
 * A clear match - [MatchThreshold.MARGIN] above the step's own line - is pressed at once, so the fast
 * path keeps its timing. A marginal one waits for a look that agrees with it: close enough in time,
 * within [settlePx] on both axes, and found at the same size. Failing that it waits at most
 * [MatchThreshold.ESCAPE_LOOKS] marginal looks and then presses anyway, so the wait is bounded - and
 * the bot still never presses on a picture it did not find.
 */
internal fun mayPress(
    now: Seen,
    previous: Seen?,
    threshold: Double,
    settlePx: Int,
    marginalLooks: Int,
    taughtFragile: Boolean = false
): Boolean {
    // A clear match presses at once only when the control was still when he taught it. On a step he
    // taught while it was moving, a clear score is the thing to distrust: the picture matched a control
    // that may already have slid out from under the press.
    if (!taughtFragile && now.score >= threshold + MatchThreshold.MARGIN) return true
    if (previous != null) {
        val gap = now.atMs - previous.atMs
        if (gap in 0..MatchThreshold.AGREEMENT_MS &&
            kotlin.math.abs(now.centreX - previous.centreX) <= settlePx &&
            kotlin.math.abs(now.centreY - previous.centreY) <= settlePx &&
            now.scale == previous.scale
        ) {
            return true
        }
    }
    return marginalLooks + 1 >= MatchThreshold.ESCAPE_LOOKS
}

/** Why a look was pressed, or which kind of wait it was. */
internal enum class PressVerdict {
    PRESS,

    /** The score was in the marginal band and the look before it did not agree. */
    HOLD_UNSETTLED,

    /** The score was clear, but the control was taught while it was moving and has not agreed yet. */
    HOLD_MOVING
}

/**
 * The verdict for one look, with the reason kept.
 *
 * The two holds are different facts and the log has to be able to tell them apart: one says the picture
 * scored weakly, the other says the picture scored well on a control that was already moving when he
 * taught it. The first wants a re-cut picture, the second wants a stiller moment to teach from - and a
 * single "held" word would hide which.
 */
internal fun pressVerdict(
    now: Seen,
    previous: Seen?,
    threshold: Double,
    settlePx: Int,
    marginalLooks: Int,
    taughtFragile: Boolean
): PressVerdict {
    if (mayPress(now, previous, threshold, settlePx, marginalLooks, taughtFragile)) return PressVerdict.PRESS
    val clear = now.score >= threshold + MatchThreshold.MARGIN
    return if (clear) PressVerdict.HOLD_MOVING else PressVerdict.HOLD_UNSETTLED
}
