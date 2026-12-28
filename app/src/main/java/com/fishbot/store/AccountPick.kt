package com.fishbot.store

/**
 * Which account a frame shows, when more than one crop scores above the threshold.
 *
 * The reader used to take the first account that cleared the bar and confirm it, so on a screen where two
 * accounts both scored - the same avatar, two similar names - the answer was whichever came first in the
 * numbering, and the whole run was labelled with that account. Everywhere else in the app a close call is
 * refused rather than guessed: the events list refuses a tie, the screenshot reader wants a margin, the
 * sweep refuses an uncertain pick.
 *
 * So: the best score wins only if it clears the runner-up by [AccountIdentity.MARGIN]. Otherwise nothing is
 * confirmed, the run stops with ACCOUNT_UNCONFIRMED, and the note names the two accounts it could not tell
 * apart - which is the one fact that makes the next teach possible.
 *
 * Pure, so the rule can be run on its own: [AccountIdentity] needs a Context, a Bitmap and the account
 * store, and a decision that writes the account on every later ledger line must not be reachable only from
 * code no test can stand up.
 */
object AccountPick {

    /** What the scores say. */
    sealed class Result {
        /** One account cleared the threshold and the runner-up did not come close. */
        data class Chosen(val id: String, val score: Double) : Result()

        /** Two accounts are too close to tell apart. Nothing is confirmed. */
        data class Ambiguous(
            val best: String,
            val bestScore: Double,
            val other: String,
            val otherScore: Double
        ) : Result()

        /** Nothing cleared the threshold. */
        object None : Result()
    }

    /**
     * Picks the account, or says why it will not.
     *
     * [scores] is every account that was measured at all, in any order. An account under [threshold] is
     * not a contender: it is not a match, so it cannot make a match ambiguous either.
     */
    fun choose(scores: List<Pair<String, Double>>, threshold: Double, margin: Double): Result {
        val ranked = scores.filter { it.second >= threshold }.sortedByDescending { it.second }
        if (ranked.isEmpty()) return Result.None
        val best = ranked[0]
        val runnerUp = ranked.getOrNull(1)
        if (runnerUp != null && best.second - runnerUp.second < margin) {
            return Result.Ambiguous(best.first, best.second, runnerUp.first, runnerUp.second)
        }
        return Result.Chosen(best.first, best.second)
    }
}
