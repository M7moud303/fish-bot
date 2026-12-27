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
