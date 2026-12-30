package com.fishbot.record

/**
 * How long a farm keeps repeating, and the game's own reasons for stopping.
 *
 * A mode run was one pass: the queue played each event once and the run ended. The game does not work
 * that way - it hands out dungeon entries, arena cards, a few free attempts a day - so the thing
 * worth doing is the same run again until the game itself says no. What must never happen is the app
 * buying the next attempt: an attempt costs gems, gems cost money, and a bot that tops itself up
 * spends his.
 *
 * There is no count of the game's chances anywhere in here, and that is deliberate. The wiki numbers
 * did not match his game, and a number copied from a wiki that is wrong in the app is worse than no
 * number: it stops a farm that still had attempts, or keeps one going that had none. The game says
 * when it is done, on its own screen, and that is what ends the loop.
 *
 * [ceiling] is not the game's cap. It is a safety ceiling of his own, so a loop that never sees the
 * game's "nothing left" cannot run all night: it is clamped, it has a default, and it is his to
 * raise. Nothing in the app ever presents it as the number of attempts the game gives.
 */
data class RunsRule(
    /** His safety ceiling on one farm. Never the game's own cap, and never shown as one. */
    val ceiling: Int = DEFAULT_CEILING,
    /** How long the farm may go on, in milliseconds, counted from its first run. */
    val budgetMs: Long,
    /**
     * The wait between one run ending and the next starting, in milliseconds.
     *
     * Not part of the decision - it is timing, and whoever plays the runs does the waiting - but it
     * belongs beside the other two: it is the third number on the same row, and a rule read without
     * it is a rule with a mystery in it.
     */
    val settleMs: Long
) {
    /** The ceiling actually used: a stored 0 or 5000 is a hand edit, not a decision. */
    fun ceilingUsed(): Int = ceiling.coerceIn(MIN_CEILING, MAX_CEILING)

    companion object {
        /** Thirty runs is about an hour of play: enough for a farm, short enough to notice. */
        const val DEFAULT_CEILING = 30

        /** Below one there is no farm at all, and above a hundred one run is a night. */
        const val MIN_CEILING = 1
        const val MAX_CEILING = 100
    }
}

/** What the farm does after a run: one more, or the reason it stops. */
sealed class Repeat {
    /** Play the run numbered [run], counting from one. */
    data class Again(val run: Int) : Repeat()

    /** Stop, and say which ending it was. */
    data class Stop(val why: StopWhy) : Repeat()
}

object RepeatRule {

    /**
     * The next thing to do after [runsDone] runs.
     *
     * The order is the rule, and it is what he is told:
     *
     *  1. a purchase sheet stops the farm before anything else - the screen is asking for money, and
     *     no other reading of it matters;
     *  2. the budget he set stops it next;
     *  3. then his own safety ceiling, which is not the game's number and is never reported as one;
     *  4. and only then the game being out of attempts, which is the good ending.
     *
     * The two signals from the game are both boolean on purpose: the used-up picture he confirmed, and
     * the entry picture no longer being there. Neither is a count, so neither can be wrong about a
     * number - but they are not the same signal, and the loop used to treat them as one.
     *
     * "The entry picture is not there" is true in two very different situations: the game went to a
     * reward or a results screen after the run, and the entry picture never loaded at all. Neither means
     * he is out of attempts, and saying so would be a fact about his game that the app does not have. So
     * only the used-up picture ends a farm as finished; the entry picture being absent is [StopWhy.END_UNKNOWN],
     * and the caller's answer to it is to walk back to the mode's screen once, not to stop.
     *
     * Every stop here is the app finishing what it was asked to do or the game refusing - never the
     * event failing - so none of them blames the event, and a farm that ends this way leaves no
     * failure streak on a row that behaved.
     */
    fun next(
        runsDone: Int,
        rule: RunsRule,
        stillOffered: Boolean,
        usedUpSeen: Boolean,
        purchaseSeen: Boolean,
        elapsedMs: Long,
        /**
         * The settle has run out of time: the loop has waited as long as it said it would for the game
         * to come back to its entry screen.
         */
        timedOut: Boolean
    ): Repeat {
        if (purchaseSeen) return Repeat.Stop(StopWhy.PURCHASE_OFFER)
        // The ceiling before the budget, because both can close on the same round and only one of the
        // two sentences is true of the next press: «وقت اللفة خلص — شغّل تاني» invites a press that the
        // ceiling then refuses with «السقف بتاع النهارده». Said in the order the presses meet them.
        if (runsDone >= rule.ceilingUsed()) return Repeat.Stop(StopWhy.SAFETY_CEILING)
        if (elapsedMs >= rule.budgetMs) return Repeat.Stop(StopWhy.FARM_BUDGET)
        if (usedUpSeen) return Repeat.Stop(StopWhy.ATTEMPTS_GONE)
        if (timedOut && !stillOffered) return Repeat.Stop(StopWhy.END_UNKNOWN)
        if (stillOffered) return Repeat.Again(runsDone + 1)
        // Nothing above held: the screen said something and the entry picture is not on it. That is the
        // same answer as a timed-out settle - the game is not where the loop can start from - and it is
        // deliberately not Again, so a loop that cannot read a screen can never spin on it.
        return Repeat.Stop(StopWhy.END_UNKNOWN)
    }
}
