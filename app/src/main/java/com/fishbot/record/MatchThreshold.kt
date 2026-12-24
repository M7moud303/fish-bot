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
}
