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
}
