package com.fishbot.record

import com.fishbot.store.StepRecord

/**
 * What a step is judged at, once the app has watched it work.
 *
 * Every step used to be judged at the same 0.86. That number is right for a step whose picture is
 * crisp on every run and wrong for one that is the right control but drawn a little differently on
 * his phone: it scores 0.80 to 0.85, misses forever, and the row is benched for art that never
 * changed. So a step that has been seen working at 0.82 is judged at 0.82 minus a margin - it is the
 * same control, and the app has the evidence.
 *
 * The history is [StepRecord], the record the app already keeps per step and per row, so the learning
 * carries from one run to the next instead of starting from nothing every time. That is the whole
 * difference between a bot that adapts and one that adapts once per run.
 *
 * The bounds matter as much as the rule:
 *
 *  - nothing happens until there are [MIN_OBSERVATIONS] hits. A step with no history keeps its
 *    configured threshold exactly, so a fresh teach behaves as it always did;
 *  - the answer never rises above the configured threshold. This can only ever make a step easier to
 *    find, never harder, so it cannot break a step that works today;
 *  - it never falls below [FLOOR]. Under that the picture is not recognised any more, and a lower
 *    number would be a wrong tap dressed up as a match - the one thing the app must not do;
 *  - the observed score is the MEDIAN of the recent hits, not the lowest. One lucky 0.72 on a busy
 *    screen must not lower the bar for every run after it.
 */
object AdaptiveThreshold {

    /** The lowest a step may ever be judged at. Under this the picture is not recognised. */
    const val FLOOR = 0.70

    /** Hits needed before the history is allowed to move a threshold. */
    const val MIN_OBSERVATIONS = 5

    /** How far under the observed good score the bar sits, so a slightly worse run still matches. */
    const val MARGIN = 0.04

    /**
     * The threshold this step runs at: its configured one, or its own observed one when that is lower.
     *
     * Pure, so the rule can be proved without a screen: [configured] is what the row says, [record] is
     * what the app has watched this step do.
     */
    fun effective(configured: Double, record: StepRecord?): Double {
        if (record == null) return configured
        // Evidence, not hits: a near miss at the taught position is evidence too, and a step that only
        // ever nearly matches is exactly the step this rule exists for.
        //
        // Anything under zero is not a score. The store used to append -1.0 sentinels into this list
        // for a visit that produced no number, and a record written by an older build can still carry
        // them: five hits at 0.90 beside five of those gave a median of -0.05, a proposal of -0.09, and
        // the floor of 0.70 - a step that failed half its visits running at the number this file says
        // is under the line where the picture is recognised at all. The store filters on read now; this
        // is the other direction, for a record this build did not write.
        val scores = record.scores.filter { it >= 0.0 }
        if (scores.size < MIN_OBSERVATIONS) return configured
        val proposed = median(scores) - MARGIN
        if (proposed >= configured) return configured
        return proposed.coerceAtLeast(FLOOR)
    }

    /**
     * The bar a step is judged at, in one place: [isPathEntry] keeps its taught threshold, everything
     * else may be lowered by its own history.
     *
     * The entry step is the first step of the row's PATH - the picture the row is recognised by - and
     * that is the only exemption. The runner used to exempt the first step of any event, and the score
     * notes the first step of the path only, so the first step of a play sequence was judged by two
     * different rules: reported at the taught number, and marked fragile at the lowered one.
     */
    fun barFor(
        configured: Double,
        record: StepRecord?,
        isPathEntry: Boolean,
        recognisedBySweep: Boolean = false
    ): Double {
        // The exemption is only for a run where the entry picture is the ONLY thing that says the event
        // is on the screen: started by name, by a mode, or from a row's own play path. On a swept run the
        // sweep has already said so - discover() decides with MatchThreshold.STEP, not with this bar - so
        // the play-phase match is a re-check of a picture just found, and holding the entry step at its
        // taught number only stops it learning. On a phone where the near probe has only just started
        // firing, that made the path's first step the one step that could never learn, and a re-teach the
        // only repair for a first picture that scores under its taught bar.
        return if (isPathEntry && !recognisedBySweep) configured else effective(configured, record)
    }

    /** The middle of the scores, so one fluke cannot decide anything. */
    private fun median(scores: List<Double>): Double {
        val sorted = scores.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[middle - 1] + sorted[middle]) / 2.0 else sorted[middle]
    }

    /**
     * The record with one more attempt folded in, ready to be written back once per visit.
     *
     * [nearScore] is the best placement the failing frame had, and [atTaughtPosition] says whether that
     * placement was where the step was taught. A miss at the taught position above [NEAR_FLOOR] is
     * evidence and moves the bar exactly as a hit at that score would; anything else is an attempt and
     * nothing more.
     */
    /**
     * Called on the miss path of `EventRows.recordStepAttempt` (EventRows:1306), beside [foldNearEvidence]: see that
     * function for why the two exist. The band table in `AdaptiveThresholdTest` (0.70-0.73) is what decides the
     * NEAR_FLOOR question, and when that is settled the two paths should be reconciled rather than either deleted.
     */
    fun foldMiss(
        record: StepRecord?,
        nearScore: Double?,
        atTaughtPosition: Boolean,
        runnerUp: Double = -1.0
    ): StepRecord {
        val now = record ?: StepRecord()
        val attempts = now.attempts + 1
        // A miss is a visit that ended without finding the step, whatever the frame held.
        val fails = now.fails + 1
        if (nearScore == null || !atTaughtPosition || nearScore < NEAR_FLOOR) {
            return now.copy(attempts = attempts, fails = fails)
        }
        // The same gap a hit needs: a near placement with a twin beside it is the wrong thing under a
        // picture that looks like the step.
        if (!clearOfTwin(nearScore, runnerUp)) return now.copy(attempts = attempts, fails = fails)
        val scores = (now.scores + nearScore).takeLast(MAX_SCORES)
        return now.copy(attempts = attempts, scores = scores, fails = fails)
    }

    /**
     * The near placement of a miss whose attempt is already counted.
     *
     * [foldMiss] counts the attempt as well as the evidence, which is the shape for a caller that has one fact
     * to report: this visit failed, and here is what the frame held. That caller is `EventRows.recordStepAttempt`,
     * which folds a hit with [fold] and a miss with [foldMiss] (EventRows:1303-1307). The runner does not take that
     * shape: at a timeout it counts the attempt itself, then probes the frame for the best placement, which is why
     * this function exists beside [foldMiss]. Both stay: the 0.70-0.73 band table in `AdaptiveThresholdTest` is what
     * decides the NEAR_FLOOR question, held until his log shows where his near scores land, and when that is settled
     * the two paths should be reconciled rather than one of them deleted. Folding the
     * probe through [foldMiss] counted that timeout twice, and only when the probe found something - so
     * a step's attempt count depended on what happened to be on the screen rather than on how often it
     * ran, and a step whose control was drawn a little differently reached the rules that read attempts
     * at half its real number of failures.
     *
     * This adds the evidence and nothing else. An unusable placement returns the record unchanged,
     * where [foldMiss] would have counted an attempt.
     */
    fun foldNearEvidence(
        record: StepRecord?,
        nearScore: Double?,
        atTaughtPosition: Boolean,
        runnerUp: Double = -1.0
    ): StepRecord {
        val now = record ?: StepRecord()
        if (nearScore == null || !atTaughtPosition || nearScore < NEAR_FLOOR) return now
        // The same gap as a hit: a placement at the taught position with a twin beside it is not the
        // picture, it is the wrong thing under a picture that looks like it.
        if (!clearOfTwin(nearScore, runnerUp)) return now
        val scores = (now.scores + nearScore).takeLast(MAX_SCORES)
        return now.copy(scores = scores)
    }

    /**
     * True when a score stands clear of the best other placement, by the gap the matcher itself refuses
     * a match under.
     *
     * A runner-up that was never measured (-1) says nothing either way, and is treated as clear: the
     * store's own path has no second score to compare with, and refusing evidence for a number it never
     * looked at would be the same mistake in the other direction.
     */
    fun clearOfTwin(score: Double, runnerUp: Double): Boolean =
        runnerUp < 0.0 || score - runnerUp >= MatchThreshold.AMBIGUITY

    /**
     * The record with one more attempt folded in, ready to be written back once per visit.
     *
     * [score] is null for an attempt that was never scored (a timeout): the attempt is counted and no
     * evidence is added, because a step that only ever misses must never have its bar lowered.
     */
    fun fold(
        record: StepRecord?,
        score: Double?,
        firstTry: Boolean,
        runnerUp: Double = -1.0
    ): StepRecord {
        val now = record ?: StepRecord()
        val attempts = now.attempts + 1
        if (score == null) return now.copy(attempts = attempts, fails = now.fails + 1)
        // A hit with a twin beside it is not evidence about this step's picture. His own frames show it:
        // four of eight crops held a placement that was not the control and scored over 0.70, one of
        // them 0.8528 - over STEP itself. Fed back as hits, those numbers walked the bar down to the
        // floor and the bot pressed the wrong thing while the report said it matched. The gap is the
        // same [MatchThreshold.AMBIGUITY] the matcher refuses a match for: without it, "it scored well"
        // says nothing about what it scored well on.
        val scores = if (clearOfTwin(score, runnerUp)) {
            (now.scores + score).takeLast(MAX_SCORES)
        } else {
            now.scores
        }
        return now.copy(
            attempts = attempts,
            // A visit that found the step breaks the streak: the diagnosis is about a step that keeps
            // failing, not one that failed ten times across its life.
            fails = 0,
            hits = now.hits + 1,
            firstTryHits = now.firstTryHits + if (firstTry) 1 else 0,
            bestScore = maxOf(now.bestScore, score),
            scores = scores
        )
    }

    /**
     * A miss that is still evidence: the best placement on the failing frame was at the taught
     * position, and it scored at least [NEAR_FLOOR].
     *
     * This is the difference between "the control is drawn a little differently" and "the screen is
     * somewhere else". Only the first may move a threshold: a placement away from the taught position
     * is the app looking at something that is not this step, and lowering the bar for it would send the
     * step chasing a screen it should not.
     */
    const val NEAR_FLOOR = 0.74

    /** The store's own bound, kept here so a fold cannot grow the list past what it writes back. */
    private const val MAX_SCORES = 10
}
