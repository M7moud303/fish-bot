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
     * The floor a teach's proof search is measured at, under the step's own bar.
     *
     * A proof is the score the step's picture found itself at on the frame it was taught from, and the
     * note he reads says when that score is weak enough that the picture will not find itself again. A
     * search made at [STEP] can only ever report scores at or above it, so the weak case was impossible
     * and both sentences written for it - the note at teach time and the row's «الصورة واخدة N% · ضعيفة»
     * - could not be reached. Measured under the bar instead, the number is a measurement and the
     * comparison against [STEP] is a decision.
     */
    const val PROOF_FLOOR = 0.45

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

    /**
     * Whether a step was taught while its control was moving.
     *
     * The field is zero on every step written before stability was measured, on every step whose anchor
     * came back null, and on every row read by a loader that did not parse it - and a crop with no still
     * pixel at all is not a picture he could have taught. So zero is not a measurement: only a value
     * above nothing and below [FRAGILE_BELOW] is, and only that makes a step fragile.
     *
     * This failed closed for a night. Zero read as fragile, fragile distrusts a confident match
     * ([mayPress]), so the press waited for a second look that agrees - and on a real screen the two
     * looks never agree, so the press never left. The bot matched every step perfectly and then did
     * nothing, which from his side is the app not reading the game at all.
     */
    fun taughtFragile(stable: Float): Boolean = stable > 0f && stable < FRAGILE_BELOW

    /**
     * The same verdict, with the recorder's own flag for the one case the number cannot state: a measured zero.
     *
     * [taughtFragile] reads zero as "not measured", and it has to - a step written before stability was kept, or
     * one whose anchor came back null, carries the same zero as a crop that genuinely moved. The recorder knows
     * which of the two it wrote: it sets the flag when a measurement exists and the share is below the bar, and its
     * own comment says a crop that moved answers 0 on purpose (AnchorReading:92 reads `share >= 0f && share < min`).
     * So a measured zero is fragile and the number says it is not, which is the one state where the run presses
     * confidently on a control that has already slid away.
     *
     * The flag alone is not enough either: the recorder also stores it when the anchor came back null, and honouring
     * that would send every step taught without a measurement down the agreeing-look path for ever. [measured] is
     * the fact that separates them - true when either share is above zero.
     */
    fun fragileVerdict(share: Float, flagged: Boolean, measured: Boolean): Boolean =
        (measured && flagged) || taughtFragile(share)

    /**
     * The same verdict, read off a stored step the way the runner reads it.
     *
     * "Measured" comes from the writer's own sentinel, not from a comparison against zero: the recorder stores -1
     * for "no anchor" and 0 for a measured zero ([AnchorReading.UNMEASURED]), and every loader hands -1 back for a
     * key that is absent, so a row taught before the near share was kept reads as no reading. `stableNear >= 0f`
     * therefore says a reading exists - including the measured zero that is fragile - and -1 says it does not.
     *
     * The share is the near one when it was measured, the wide one otherwise: the fragile rule was tuned on a pair
     * one frame apart, and the wide number is taken from an older frame.
     *
     * Reading "measured" as `stable > 0f || stableNear > 0f` instead is the defect this replaces: it computed the
     * verdict's own input from the two numbers the verdict describes, so a picture with no still cell on either -
     * 0/0, the one case the flag was written for - came back not fragile and the press dropped without the
     * confirmed shot, on an element that had moved.
     */
    fun storedFragile(stable: Float, stableNear: Float, flagged: Boolean): Boolean =
        fragileVerdict(
            share = if (stableNear > 0f) stableNear else stable,
            flagged = flagged,
            measured = stableNear >= 0f
        )
    /**
     * What a placement has to score on the edge route to be worth proposing.
     *
     * The edge route is what still sees a control after a reskin: the fills changed, the outline did
     * not. It runs only when the luma search has found nothing, and its answer is a proposal rather
     * than a press - two controls can share an outline - so this number decides what he is offered,
     * not what is tapped. It is lower than [STEP] because an outline is a coarser thing to compare
     * than a picture, and higher than [CHROMA] because a shape match is the only evidence there is.
     */
    const val EDGE = 0.78

    /**
     * How close the best placement anywhere else may come to the winner before the screen is read as
     * holding two of the same thing.
     *
     * Match already carries the runner-up, and until now nothing acted on it: a placement scoring 0.90
     * with an identical 0.898 three hundred pixels away was pressed exactly like a unique one. His
     * screens are full of lookalikes - rows in a list, element slots whose pictures ship together,
     * repeated claim buttons, fish grids - so a step taught on one of a pair was a coin flip, and a
     * wrong press is not a miss: it is a tap on the wrong thing, which surfaces as the next step
     * failing.
     *
     * Calibrated, and it came to 0.15 rather than the 0.02 the shape of this first suggested.
     * Measured on the fixture in MatcherAmbiguityTest (720x1440, a whole-number grid scale): two
     * copies of one control on one screen leave a gap of -0.118 between winner and runner-up - the
     * runner-up can be the higher of the two, because the copy that lands on a whole grid pixel reads
     * better than the one the walk reached first - and a unique control on the same screen leaves a
     * gap of 0.378.
     *
     * The margin has to be generous for a reason that has nothing to do with the art: at 640 wide the
     * grid scale is 3.5556, the two copies land on different fractions of a grid pixel, and the same
     * pair then reads 0.9640 against 0.8428 - a gap of 0.121. A gate at 0.02 would miss that pair
     * completely. 0.15 covers both cases with room on each side.
     *
     * There are no recorded frames in the tree to calibrate on - the only real pictures in it are the
     * element art and the launcher icons - so this is a synthetic fixture and it needs his frames
     * before anyone trusts it on a screen. If a real screen ever refuses a control that is there
     * once, this is the constant to raise, and the ledger now says which refusals were this one.
     */
    const val AMBIGUITY = 0.15

    /**
     * Whether two placements are two of the same control, by the number the run refuses on.
     *
     * One predicate, because three places asked the question with three numbers: the matcher refuses a
     * duplicate under [AMBIGUITY] (0.15), and the two cards that tell him «فيه زرار تاني شبهها» tested a
     * literal 0.05 - the same number as [TIE], which is documented for a different question. The
     * calibration paragraph above measures the duplicate case at gaps of 0.118 and 0.121, so the cards
     * said nothing about exactly the pairs the run refuses, and he re-taught from the same control and
     * got the same percentage back with no exit either screen named.
     *
     * The twin number comes from the search on the frame the picture was cut from, so it knows that one
     * frame: a control that is single there and doubled elsewhere is still invisible to both.
     */
    fun isTwin(proof: Double, runnerUp: Double): Boolean =
        proof >= 0.0 && runnerUp >= 0.0 && proof - runnerUp < AMBIGUITY

    /**
     * Whether what he should be told is "there is a second control like it".
     *
     * Only when the winner itself reached [STEP]. Below it the picture did not match at all, and there
     * is no ambiguity to report: the cards said «فيه زرار تاني شبهها» for a picture that would have been
     * refused as a miss, and the sentence sent him to re-teach from the same control - which is how a
     * row keeps its weak picture and keeps refusing. The two cards already reached the weak sentence
     * first, by the order of their branches; this makes the guarantee a predicate instead of an order,
     * so a later edit cannot put the twin sentence in front of it.
     */
    fun saysTwin(proof: Double, runnerUp: Double): Boolean =
        proof >= STEP && isTwin(proof, runnerUp)

    /**
     * How far apart two placements have to be in mean colour before they are read as two different
     * things.
     *
     * The answer to the gate refusing too much: the commonest pair on his screens is two controls of
     * one shape in different colours, and the brightness score cannot tell them apart. Their mean
     * chroma is read on both placements - red-minus-green and green-minus-blue - and the distance
     * between the two is what this compares against.
     *
     * Calibrated on the fixture in MatcherAmbiguityTest: a red control and a blue one of the same
     * shape measure 153.2 apart; two copies of the same colour are 0 apart; and a copy at 70%
     * brightness - a shadow, or a panel over it - is 38.2 apart, which is a difference of light
     * rather than of colour and must not be read as two things. 60 sits between 38.2 and 153.2.
     */
    const val COLOUR_SEPARATION = 60.0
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
    taughtFragile: Boolean = false,
    /**
     * How far apart this phone's frames actually arrive. Zero keeps the shipped window.
     *
     * [AGREEMENT_MS] is "about two frame gaps" at the rate it was written for. At one frame a second
     * two looks are a thousand milliseconds apart, so the window was false every time: the agreement
     * branch was unreachable on his phone and a step taught while moving - the one step where the
     * confirmation is the whole point - waited out the escape hatch and then pressed unconfirmed.
     */
    frameGapMs: Long = 0L
): Boolean {
    // A clear match presses at once only when the control was still when he taught it. On a step he
    // taught while it was moving, a clear score is the thing to distrust: the picture matched a control
    // that may already have slid out from under the press.
    if (!taughtFragile && now.score >= threshold + MatchThreshold.MARGIN) return true
    if (previous != null) {
        val gap = now.atMs - previous.atMs
        // The floor, not a replacement: a fast phone keeps the shipped window, and a slow one gets two
        // of its own frame gaps, which is what the constant was always describing.
        val agreement = maxOf(MatchThreshold.AGREEMENT_MS, 2L * frameGapMs)
        if (gap in 0..agreement &&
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
    taughtFragile: Boolean,
    /** See [mayPress]: the phone's own frame gap, zero for the shipped window. */
    frameGapMs: Long = 0L
): PressVerdict {
    if (mayPress(now, previous, threshold, settlePx, marginalLooks, taughtFragile, frameGapMs)) {
        return PressVerdict.PRESS
    }
    val clear = now.score >= threshold + MatchThreshold.MARGIN
    return if (clear) PressVerdict.HOLD_MOVING else PressVerdict.HOLD_UNSETTLED
}
