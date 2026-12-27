package com.fishbot.learn

import com.fishbot.record.RunLedger

/**
 * The run ledger read back as the thing a threshold can be argued from.
 *
 * [com.fishbot.record.RunLedger] writes one line per attempt and nothing reads it, which is right:
 * a run must never decide anything from its own history. Reading it is a separate act, done when
 * there is enough of it to say something, and this is the reading.
 *
 * What it answers that a single line cannot: how much room a step's real matches have above the
 * line, how close its misses have come to it, and whether the step is drifting. The line itself is
 * the wrong unit for that - one attempt says nothing - so attempts are folded into one summary per
 * step, the same summary [ThresholdPolicy] judges.
 *
 * A timeout line carries no score: the runner gives up at the threshold, and the best score under
 * it is not in the line. That attempt is counted and left unscored rather than counted as a zero,
 * because a zero would read as "the step was nowhere on the screen" when the truth is "the step was
 * somewhere between the line and nothing, and nobody wrote down where".
 */
object AttemptHistory {

    /** One attempt, as the ledger wrote it. */
    /**
     * Outcomes the runner writes. A hit is a hit and a miss is a miss; anything else is a word this
     * reader has not been taught yet, and an unread word must never become a miss - a miss raises a
     * threshold, and a threshold raised on evidence nobody understood is exactly the kind of quiet
     * change this track exists to avoid.
     */
    private val HIT = "found"
    private val MISSES = setOf("timeout", "miss", "skipped", "skipped-late")

    /**
     * Words that say the runner refused to press, rather than that the step was not there.
     *
     * Kept out of [MISSES] and out of the unscored count on purpose: both of those feed judgements -
     * a miss raises a line, and unscored attempts count toward "this step has never been found, the
     * picture is the problem" - and a refusal to guess at a control that appeared twice says nothing
     * about either. It is counted in [Health.refusals] so the day can say how often it happened.
     */
    private val REFUSALS = setOf(RunLedger.AMBIGUOUS)

    /**
     * One `key=value` field. The value runs to the next field, because a step id may hold a space:
     * splitting on spaces would cut it in half and silently rename the step.
     */
    private val FIELD = Regex("([a-z]+)=([^=]*?)(?=\\s[a-z]+=|$)")

    data class Attempt(
        val stepId: String,
        /** The best score on the frame, or null when the attempt recorded none (a timeout). */
        val score: Double?,
        /** The best score anywhere else on the frame, or null. */
        val second: Double?,
        /** The threshold this attempt ran with. */
        val threshold: Double,
        /** What came of it: found, timeout, and whatever else the runner learns to say. */
        val outcome: String,
        val waitedMs: Long = 0L,
        /**
         * The capture's frame rate when this attempt ran, or -1 when the line did not say.
         *
         * It is what lets a later verdict say "this step only times out when the capture is slow"
         * instead of "this step is bad", and it is the difference between a report that explains a
         * run and one that only lists it.
         */
        val fps: Double = -1.0
    ) {
        val found: Boolean get() = outcome == HIT

        /** A word this reader knows to be a failure, as opposed to one it has never seen. */
        val missed: Boolean get() = outcome in MISSES

        /** The runner would not press because the control appeared twice: neither a hit nor a miss. */
        val refused: Boolean get() = outcome in REFUSALS
    }

    /**
     * What a step's attempts say. [worstHit] is the lowest score that was still a real match - the
     * floor a threshold must stay under - and [bestMiss] the highest score that was not: the nearest
     * this step has come to a wrong tap.
     */
    data class Health(
        val stepId: String,
        val hits: Int,
        val misses: Int,
        /** Attempts that failed without a score: a timeout that never said how near it came. */
        val unscored: Int,
        val worstHit: Double,
        val bestMiss: Double,
        val medianHit: Double,
        val lastThreshold: Double,
        /**
         * The 90th percentile of how long this step's hits took to appear, in milliseconds, or 0 when
         * there are no hits. The step's own measured time, not the flat budget it was taught with.
         */
        val p90Wait: Long = 0L,
        /**
         * Timeouts that came close to the step's own measured wait rather than to a picture that was
         * not there: the app's budget was short, not the step's.
         *
         * Kept apart from [misses] on purpose. A late timeout is not evidence that the step stopped
         * matching, so it may not raise a threshold, bench a row or argue for a re-teach - the same
         * reason [unscored] is kept out of every judgement below.
         */
        val lateTimeouts: Int = 0,
        /**
         * Attempts the runner refused to press because the control appeared twice.
         *
         * Beside [unscored] rather than inside it: the two read the same from a distance and are
         * different facts, and every rule that reads [unscored] reads it as "looked and found nothing
         * usable". A refusal found the control twice and declined to choose.
         */
        val refusals: Int = 0
    ) {
        val total: Int get() = hits + misses + unscored + refusals

        /** A step that has never been found is not a step with a bad threshold. */
        val neverFound: Boolean get() = hits == 0

        /** The room between the highest miss and the lowest hit. Nothing when either side is empty. */
        val gap: Double get() = if (hits == 0 || misses == 0) Double.NaN else worstHit - bestMiss
    }

    /**
     * One ledger line, or null when the line is not one this can read.
     *
     * The format is `key=value` pairs separated by spaces, written by RunLedger.line. A missing step
     * id or a line with no outcome is not an attempt, and a line that cannot be read is dropped
     * rather than guessed at: a wrong attempt is worse than a missing one.
     */
    fun parse(line: String): Attempt? {
        if (line.isBlank()) return null
        // A run boundary is not an attempt. The ledger now carries `run=begin` and `run=end` lines so
        // one run can be told from the next, and they have no step and no outcome - but a reader that
        // counted them anyway would inflate a step's history, and this one is read to argue about
        // thresholds. The first field is what says what the line is.
        if (line.trim().startsWith("run=")) return null
        val fields = LinkedHashMap<String, String>()
        for (match in FIELD.findAll(line.trim())) {
            fields[match.groupValues[1]] = match.groupValues[2].trim()
        }
        val id = fields["step"]?.takeIf { it.isNotBlank() } ?: return null
        val outcome = fields["outcome"]?.takeIf { it.isNotBlank() } ?: return null
        return Attempt(
            stepId = id,
            score = fields["score"]?.toDoubleOrNull(),
            second = fields["second"]?.toDoubleOrNull(),
            threshold = fields["threshold"]?.toDoubleOrNull() ?: 0.0,
            outcome = outcome,
            waitedMs = fields["waited"]?.toLongOrNull() ?: 0L,
            fps = fields["fps"]?.toDoubleOrNull() ?: -1.0
        )
    }

    /** Every readable attempt in a ledger file's text. */
    fun parseAll(text: String): List<Attempt> =
        text.lineSequence().mapNotNull { parse(it) }.toList()

    /** Folds a step's attempts into the summary a threshold is judged from. */
    fun health(stepId: String, attempts: List<Attempt>, budgetMs: Long = 0L): Health? {
        if (attempts.isEmpty()) return null
        val hits = attempts.filter { it.found && it.score != null }.map { it.score!! }.sorted()
        val misses = attempts.filter { it.missed && it.score != null }.map { it.score!! }
        // How long the hits took to appear: the number the budget is argued from.
        val waits = attempts.filter { it.found }.map { it.waitedMs }.sorted()
        val p90 = if (waits.isEmpty()) 0L else waits[((waits.size * 9 + 9) / 10 - 1).coerceIn(0, waits.size - 1)]
        // A timeout is late when it waited most of what this step is known to need, or most of the
        // budget it ran with: either is evidence that the wait ran out, not that the picture was absent.
        val lateFloor = listOf(p90 * 3 / 5, budgetMs * 3 / 5).filter { it > 0L }.minOrNull() ?: Long.MAX_VALUE
        val late = attempts.count {
            (it.outcome == "timeout" || it.outcome == "late") && it.waitedMs >= lateFloor
        }
        return Health(
            stepId = stepId,
            hits = hits.size,
            misses = misses.size,
            // Everything that was not a hit and cannot be read as a failure, scored or not: it is
            // counted so the step's history is honest about how much was looked at, and it is kept
            // out of every judgement below.
            unscored = attempts.count { !it.found && !it.refused && (!it.missed || it.score == null) },
            // With no hit there is no floor to stay under, and a 0.0 would read as "any threshold
            // is safe". Zero is the honest answer and every rule below refuses to use it anyway.
            worstHit = hits.firstOrNull() ?: 0.0,
            bestMiss = misses.maxOrNull() ?: 0.0,
            medianHit = if (hits.isEmpty()) 0.0 else hits[hits.size / 2],
            lastThreshold = attempts.lastOrNull { it.threshold > 0.0 }?.threshold ?: 0.0,
            p90Wait = p90,
            lateTimeouts = late,
            refusals = attempts.count { it.refused }
        )
    }

    /** Every step's health from a whole ledger, keyed by step id. */
    fun healthOf(attempts: List<Attempt>): Map<String, Health> {
        val out = LinkedHashMap<String, Health>()
        for ((stepId, group) in attempts.groupBy { it.stepId }) {
            health(stepId, group)?.let { out[stepId] = it }
        }
        return out
    }
}
