package com.fishbot.learn

import com.fishbot.learn.AttemptHistory.Health

/**
 * The one thing the app is allowed to suggest about a threshold: make it stricter.
 *
 * A stale template does not need a lower threshold, it needs a new picture. The measurement that
 * settled this: after a reskin, a shipped template scored 0.53 to 0.59 against the new art. At 0.5
 * it found three hits and also matched a different item and clicked it; at 0.6 it found nothing. Six
 * hundredths separate "finds nothing" from "finds the wrong thing". A threshold lowered to keep an
 * old picture alive is a threshold lowered into that band, so this policy never lowers one, however
 * much evidence says a step is missing.
 *
 * What it does instead is the other direction. A miss that came close to the line is the step
 * drifting - a small change in the game, a phone rendering it slightly differently - and the answer
 * is to raise the line above where the misses now reach, as long as every real hit still clears it
 * with room to spare. When no number can separate the misses from the hits, it says so and asks for
 * a new picture instead of inventing a number.
 *
 * A proposal is never applied here. It is shown to him with the evidence, and the value he accepts
 * is what a run reads. The numbers below are limits on what may be proposed, not what may happen.
 */
object ThresholdPolicy {

    /** A threshold under this is not a match any more, whatever the history says. */
    const val FLOOR = 0.80

    /** And over this, a real match on a real phone would start missing for no reason. */
    const val CEILING = 0.95

    /** How far above the highest miss a raised threshold has to sit to be worth anything. */
    const val MARGIN = 0.03

    /** A miss closer than this to the threshold is the step drifting, not the step being absent. */
    const val NEAR = 0.05

    /** Below this many real hits there is no "normal" to protect, only noise. */
    const val MIN_HITS = 5

    /** And below this many misses there is nothing to separate. */
    const val MIN_MISSES = 2

    /** One proposal moves a threshold by at most this much: a step, not a jump. */
    const val MAX_STEP = 0.04

    /** A change smaller than this is not worth his attention. */
    const val MIN_CHANGE = 0.01

    /** One suggested number, with the sentence he will read beside it. */
    data class Proposal(val stepId: String, val from: Double, val to: Double, val because: String)

    /**
     * What the history supports: a stricter threshold, or nothing to change, or a new picture.
     *
     * [current] is the threshold the step runs with today. [needsRecut] is set only when the evidence
     * says no number can help - never as a general "this step looks bad".
     */
    data class Verdict(
        val proposal: Proposal?,
        val needsRecut: Boolean,
        val because: String,
        /**
         * Which rule produced this verdict, for a reader that has to say it in its own words.
         *
         * [because] is a sentence; a caller that needs to know WHY - to prefix its own sentence, or
         * to decide what evidence to show - would otherwise match on that sentence's text, and two
         * copies of a rule is how a card ends up disagreeing with the policy it quotes.
         */
        val reason: Reason = Reason.NONE
    )

    /** The rule that decided a verdict. [NONE] only for a verdict built by hand. */
    enum class Reason {
        NONE,
        /** No attempts at all for this step. */
        NO_MEASUREMENTS,
        /** Never found, and tried enough times that the picture is the suspect. */
        NEVER_FOUND,
        /** Never found, but not tried enough times to say anything. */
        NEVER_TRIED,
        /**
         * Never found, and the timeouts waited out the step's own budget: the wait is the suspect, not the picture.
         *
         * Its own rule because the two verdicts ask him for opposite things - one to re-teach the picture, one to
         * give the step more time - and the evidence for this one is on every line of the ledger, in `waited=`.
         */
        LATE_TIMEOUT,
        /** Found only through the tree's words, so the picture was never tested. */
        TEXT_ONLY,
        /** Too few real hits to know what normal looks like. */
        FEW_HITS,
        /** Too few scored misses to know where they reach. */
        FEW_MISSES,
        /** Misses far below the line: the step was simply not on that screen. */
        FAR_MISS,
        /** Misses reach as high as the hits: no threshold separates them. */
        NO_SEPARATION,
        /** The line is already as high as one move may take it, and the misses are still close. */
        AT_CEILING,
        /** Nothing to change: today's line is enough for what was seen. */
        ENOUGH,
        /** A stricter line is supported by the evidence. */
        RAISE
    }

    fun judge(health: Health, current: Double): Verdict {
        if (health.total == 0) return Verdict(null, false, "مفيش قياسات لسه", Reason.NO_MEASUREMENTS)
        if (health.neverFound) {
            // A refusal is in neither term: REFUSALS is disjoint from MISSES, and the unscored count
            // skips refused attempts on purpose. Subtracting it took away looks that were never added -
            // two misses beside one refusal counted as one, and one miss beside three counted as minus
            // two - so a step that really was looked for twice was told «لسه ما اتنفذتش» while the same
            // two misses without a refusal beside them earned the re-teach. If unscored ever starts
            // absorbing refusals, the subtraction belongs in that count, not here.
            val looked = health.misses + health.unscored
            // Before the re-teach: a step whose timeouts waited out most of its own budget is not a step with a
            // wrong picture, it is a step with a short wait - the control appeared just after the timeout. The
            // sentence he read for that was «المشكلة في الصورة مش في الرقم», so he re-taught a picture that was
            // fine and the step kept timing out. Half the looks or more is the bar: one late timeout beside three
            // early ones is a picture that is not there, and the count that decides it was in the ledger all along.
            if (looked > 0 && health.lateTimeouts * 2 >= looked) {
                return Verdict(
                    null,
                    needsRecut = false,
                    because = "الوقت خلص والخطوة بتظهر بعده — " + com.fishbot.ui.Counts.attempts(health.lateTimeouts) +
                        " من " + com.fishbot.ui.Counts.attempts(looked) + " استنت لآخر الوقت. زوّد وقت الخطوة بدل ما تعلّمها تاني",
                    reason = Reason.LATE_TIMEOUT
                )
            }
            return if (looked >= MIN_MISSES) {
                Verdict(
                    null,
                    needsRecut = true,
                    because = "الخطوة ما اتلاقتش ولا مرة في ${com.fishbot.ui.Counts.attempts(health.misses + health.unscored)} — المشكلة في الصورة مش في الرقم",
                    reason = Reason.NEVER_FOUND
                )
            } else {
                Verdict(null, false, "لسه ما اتنفذتش على شاشة فيها الخطوة", Reason.NEVER_TRIED)
            }
        }
        if (health.neverScored) {
            // Found, but never by its picture: every hit came through the tree's words. The picture has
            // not been tested at all, so "the picture is wrong" would be a verdict about something no
            // attempt measured - and its own sentence is a different thing to be told.
            return Verdict(
                null,
                false,
                "الخطوة اتلاقت من كلام الشجرة بس (${com.fishbot.ui.Counts.times(health.textHits)}) — الصورة نفسها ما اتجربتش لسه",
                Reason.TEXT_ONLY
            )
        }
        if (health.hits < MIN_HITS) {
            return Verdict(null, false, "محتاج ${com.fishbot.ui.Counts.times(MIN_HITS)} اتلاقت على الأقل، عندنا ${health.hits}", Reason.FEW_HITS)
        }
        if (health.misses < MIN_MISSES) {
            // Timeouts without a score cannot say where the misses reach, and guessing they were far
            // away would be inventing the very number this is meant to read.
            return Verdict(null, false, "مفيش ولا miss مسجّل بدرجة يتكلم عنه", Reason.FEW_MISSES)
        }
        // Misses far below the line are the step simply not being on that screen, which is normal:
        // every event has steps that only appear on some screens. Only a miss that came near the
        // line says the line itself is in the wrong place.
        if (health.bestMiss < current - NEAR) {
            return Verdict(null, false, "أعلى miss عند ${fmt(health.bestMiss)} — بعيد عن الحد، مفيش حاجة تتغير", Reason.FAR_MISS)
        }
        val wanted = health.bestMiss + MARGIN
        val allowed = health.worstHit - MARGIN
        if (wanted > allowed) {
            // The six-hundredths band, in this step's own numbers: the misses reach as high as the
            // hits go. No threshold separates them, and the picture is what has to change.
            return Verdict(
                null,
                needsRecut = true,
                because = "أعلى miss ${fmt(health.bestMiss)} وأقل hit ${fmt(health.worstHit)} — مفيش رقم يفصلهم",
                reason = Reason.NO_SEPARATION
            )
        }
        val to = round(minOf(wanted, current + MAX_STEP, CEILING))
        if (to <= current + MIN_CHANGE - 1e-9) {
            // The misses demand a line this app does not allow, and today's line is already as high
            // as a single move may take it: the step is at the limit of what a number can do.
            return if (wanted > CEILING) {
                Verdict(null, true, "وصلنا آخر رقم مسموح والـmisses لسه قريبة — محتاج صورة جديدة", Reason.AT_CEILING)
            } else {
                Verdict(null, false, "الحد الحالي ${fmt(current)} كفاية على اللي شفناه", Reason.ENOUGH)
            }
        }
        return Verdict(
            Proposal(
                stepId = health.stepId,
                from = current,
                to = to,
                because = "أعلى miss ${fmt(health.bestMiss)}، أقل hit ${fmt(health.worstHit)} — ارفع الحد"
            ),
            needsRecut = false,
            because = "",
            reason = Reason.RAISE
        )
    }

    /**
     * What a step's threshold should be when it has just been given a new picture.
     *
     * A policy that only ever raises has one way to go wrong: every drifting miss raises the line a
     * little, nothing ever lowers it, and after a season the step sits at the ceiling and starts
     * missing the matches it used to make. The evidence that justified each raise was evidence about
     * the OLD picture, and a re-cut throws it away - the new picture has never been looked for.
     *
     * So the line goes back to what he taught. That is not the loosening this policy refuses: the
     * refusal is a lower number used to keep a stale picture alive. This is the taught number used
     * because the stale picture is gone, and it is the same rule in the same direction - what is
     * learned may only ever subtract from what he taught, and here nothing has been learned yet.
     */
    fun afterNewPicture(from: Double, taught: Double): Proposal? {
        if (taught <= 0.0) return null
        if (from <= taught + MIN_CHANGE - 1e-9) return null
        return Proposal(
            stepId = "",
            from = from,
            to = round(taught),
            because = "صورة جديدة — الحد يرجع للي انت علمته"
        )
    }

    /** Two decimals, because a threshold is read by a person and stored as a number. */
    fun round(v: Double): Double = kotlin.math.round(v * 100.0) / 100.0

    /**
     * A threshold or a score as he reads it: 0.82 is «82%».
     *
     * Public because the review writes the same numbers into a sentence, and two formatters is how a
     * card ends up saying 83% where the proposal says 0.83.
     */
    fun pct(v: Double): String = (round(v) * 100).toInt().let { "$it%" }

    private fun fmt(v: Double): String = pct(v)
}
