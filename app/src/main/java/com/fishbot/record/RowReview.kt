package com.fishbot.record

import com.fishbot.learn.AttemptHistory
import com.fishbot.learn.ThresholdPolicy

/**
 * What one row's own history says should change, said in a sentence he can act on.
 *
 * The app writes the ledger and never read it back. [AttemptHistory] folds it into a per-step health,
 * [ThresholdPolicy] judges that health, and both had no production caller: when the art drifts, the
 * step fails, the row goes to REVIEW, then benches, and he re-teaches a step the numbers already
 * explained. This is the reading that closes the loop, and it only reads.
 *
 * Three things it deliberately does not do:
 *
 * - It never writes. Nothing here touches the library, the ledger or a threshold: a proposal is shown
 *   to him with its evidence, and the value he accepts is what a run reads.
 * - It never lowers a threshold, never proposes a number outside [ThresholdPolicy]'s limits, and
 *   never turns "I have not seen enough" into a proposal. The empty case is the policy's own sentence
 *   for no measurements, not an empty proposal.
 * - It never mixes events. A step id is only unique inside its event, so a review of one row reads
 *   that row's attempts and nothing else.
 *
 * The account is on the line: RunLedger writes acct=, and [AttemptHistory.Attempt.account] reads it
 * (with the older `account` key as a fallback for lines already on his phone). [Review.accountScoped]
 * says whether this review could use it, so a card can say "these numbers are the row's" honestly
 * instead of implying more than the ledger knows - and it is false only when the caller passed no
 * account or no line names one.
 */
object RowReview {

    /** What a step's line is asking him to do. */
    enum class Kind {
        /** A stricter threshold is supported by the evidence. */
        RAISE,

        /** No number can separate the misses from the hits: the picture is what has to change. */
        RECUT,

        /** Nothing to change, or not enough evidence to say anything. */
        NOTHING
    }

    /**
     * One step, one sentence.
     *
     * [sentence] is what he reads. [evidence] is the numbers behind it when the sentence does not
     * carry them itself, and empty when it does.
     */
    data class StepLine(
        val stepId: String,
        val kind: Kind,
        val sentence: String,
        val evidence: String,
        /** The number to show him, for the tap that applies it. Null unless [kind] is RAISE. */
        val proposal: ThresholdPolicy.Proposal?,
        /** The threshold this step runs with today, as the review was told. */
        val current: Double,
        /** Which rule of the policy produced this line. */
        val reason: ThresholdPolicy.Reason
    )

    /**
     * A row's review.
     *
     * [lines] holds one entry per step, in the order it was given. [changes] is the subset worth
     * showing first: the steps something can be done about.
     */
    data class Review(
        val event: String,
        val lines: List<StepLine>,
        /** Attempts in the ledger that belonged to this event and were read. */
        val attempts: Int,
        /**
         * False when an account was asked for and no line said which account it was, so the review
         * could not narrow to it. The event filter still scopes the attempts; this only says the
         * account filter did not run.
         */
        val accountScoped: Boolean
    ) {
        val changes: List<StepLine> get() = lines.filter { it.kind != Kind.NOTHING }

        /** True when there is nothing for him to do. */
        val nothingToDo: Boolean get() = changes.isEmpty()

        /** The steps asking for a new picture. */
        fun recuts(): List<String> = lines.filter { it.kind == Kind.RECUT }.map { it.stepId }

        /** The steps asking for a stricter line. */
        fun raises(): List<String> = lines.filter { it.kind == Kind.RAISE }.map { it.stepId }
    }

    /**
     * The review of one row.
     *
     * [ledger] is the whole ledger's text. [event] is the row's event id, and only that event's
     * attempts are read. [steps] is the row's steps in the order they should be shown; empty means
     * every step the ledger has for this event, in the order it first appears. [current] answers the
     * threshold each step runs with today - the library's number, not the ledger's - and a step whose
     * threshold it cannot answer for is left alone rather than judged against zero.
     *
     * [account] is the account the row is being reviewed under. It narrows the attempts only when the
     * lines carry an account at all; see [Review.accountScoped].
     */
    fun of(
        ledger: String,
        event: String,
        steps: List<String> = emptyList(),
        account: String? = null,
        /**
         * The wait each step actually runs with, for the late-timeout count. A step that never hit has no p90, so
         * without this number the count that says "the timeouts ran out of time" is always zero - see
         * [AttemptHistory.healthOf]. Before [current], because current is the trailing lambda every caller passes.
         */
        budget: (String) -> Long = { 0L },
        current: (String) -> Double
    ): Review {
        val forEvent = AttemptHistory.parseAll(ledger).filter { it.event == event }
        val saysAccount = forEvent.any { it.account.isNotEmpty() }
        val scoped = if (account != null && saysAccount) {
            forEvent.filter { it.account == account }
        } else {
            forEvent
        }
        val health = AttemptHistory.healthOf(scoped, budget)

        val order = steps.ifEmpty { health.keys.toList() }
        val lines = ArrayList<StepLine>(order.size)
        for (stepId in order) {
            val h = health[stepId] ?: zero(stepId)
            val threshold = current(stepId).takeIf { it > 0.0 } ?: h.lastThreshold
            lines.add(stepLine(h, threshold))
        }
        return Review(
            event = event,
            lines = lines,
            attempts = scoped.size,
            accountScoped = account != null && saysAccount
        )
    }

    /** One step's line, from its health and the threshold it runs with today. */
    fun stepLine(health: AttemptHistory.Health, current: Double): StepLine {
        // A threshold of zero is not a strict line, it is a step the review was told nothing about.
        // Judging it would propose a number built on a zero nobody measured.
        if (current <= 0.0) {
            return StepLine(
                stepId = health.stepId,
                kind = Kind.NOTHING,
                sentence = "الحد الحالي مش معروف للخطوة دي — مفيش اقتراح",
                evidence = "",
                proposal = null,
                current = current,
                reason = ThresholdPolicy.Reason.NONE
            )
        }
        val verdict = ThresholdPolicy.judge(health, current)
        val proposal = verdict.proposal
        if (proposal != null) {
            return StepLine(
                stepId = health.stepId,
                kind = Kind.RAISE,
                // The sentence said «مفيش زرار بيرفعه دلوقتي» while there was no writer at all: the
                // review proposed a number and nothing in the app could write it, so the only repair
                // for a drifting step was a re-teach - which writes the bar back to the number this
                // same sentence says is too low. The writer and the button exist now, so the sentence
                // carries the evidence and the button carries the number.
                sentence = "الحد محتاج يرفع من ${ThresholdPolicy.pct(proposal.from)} لـ" +
                    "${ThresholdPolicy.pct(proposal.to)} — أعلى miss ${ThresholdPolicy.pct(health.bestMiss)}، " +
                    "أقل hit ${ThresholdPolicy.pct(health.worstHit)}.",
                evidence = "",
                proposal = proposal,
                current = current,
                reason = verdict.reason
            )
        }
        if (verdict.needsRecut) {
            // The one case the policy reaches by numbers alone says its reason in the same words every
            // time, and the numbers belong beside it rather than inside it. The other two recut cases
            // - never found, and at the ceiling - already carry their own evidence in the sentence.
            val separation = verdict.reason == ThresholdPolicy.Reason.NO_SEPARATION
            return StepLine(
                stepId = health.stepId,
                kind = Kind.RECUT,
                sentence = if (separation) "الصورة محتاجة تتغير — مفيش رقم يفصلهم" else verdict.because,
                evidence = if (separation) {
                    "أعلى miss ${ThresholdPolicy.pct(health.bestMiss)}، أقل hit ${ThresholdPolicy.pct(health.worstHit)}"
                } else {
                    ""
                },
                proposal = null,
                current = current,
                reason = verdict.reason
            )
        }
        return StepLine(
            stepId = health.stepId,
            kind = Kind.NOTHING,
            sentence = verdict.because,
            evidence = "",
            proposal = null,
            current = current,
            reason = verdict.reason
        )
    }

    /** A step with no attempts: the policy's own answer for no measurements, built honestly. */
    private fun zero(stepId: String) = AttemptHistory.Health(
        stepId = stepId,
        hits = 0,
        misses = 0,
        unscored = 0,
        worstHit = 0.0,
        bestMiss = 0.0,
        lastThreshold = 0.0
    )
}
