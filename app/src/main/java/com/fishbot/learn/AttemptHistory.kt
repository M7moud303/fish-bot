package com.fishbot.learn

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
    private val TEXT_ROUTE = "text"
    private val MISSES = setOf("timeout", "miss", "skipped", "skipped-late")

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
        val fps: Double = -1.0,
        /** The colour separation the gate accepted this hit on, or -1 when it did not decide it. */
        val colour: Double = -1.0,
        /**
         * The event this attempt belonged to, as the line wrote it.
         *
         * A step id is only unique inside its event: the same picture taught in two events is two
         * steps with two ids, and a review that folded them together would argue about a threshold
         * using another event's misses.
         *
         * Last in the list on purpose: every construction of an Attempt in this codebase and in its
         * tests passes the older fields by position, and a field inserted in the middle renames them.
         */
        val event: String = "",
        /**
         * The account the line says this attempt ran on, or empty when it says nothing.
         *
         * Nothing writes this field yet - the ledger's attempt line has no `account=` - so it is
         * empty on every line the app has produced so far. It is read anyway, because a reader that
         * needs it must not invent a filter that silently does nothing when the field arrives.
         */
        val account: String = ""
    ) {
        /**
         * A hit is the word itself or the word with a route after it: found, found:exact,
         * found:scaled, found:text, found:colour62.
         *
         * It used to be the bare word, so every routed hit - every hit the app has recorded since the
         * search learned to say which route found it - was read as a word this reader had not been
         * taught, and an unread word is not counted as evidence. A step that only ever matched through
         * a route therefore looked like a step that had never matched at all. The test below is the one
         * that would have caught it.
         */
        val found: Boolean get() = outcome == HIT || outcome.startsWith("$HIT:")

        /** Found through the tree's words rather than the picture: its score is not a measurement. */
        val textHit: Boolean get() = outcome == "$HIT:$TEXT_ROUTE"


        /** A word this reader knows to be a failure, as opposed to one it has never seen. */
        val missed: Boolean get() = outcome in MISSES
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
        /**
         * Hits whose score came from the matcher, and hits whose score did not.
         *
         * A text hit - found through the tree's words rather than the picture - is written with a
         * synthetic score of 1.0, because the runner has to put something on the line. That number is
         * not a measurement: no picture produced it. Counted among the hits it flatters every figure a
         * threshold is judged by, and the step looks healthy on a picture that has never once been
         * looked for.
         */
        val exactHits: Int = hits,
        val textHits: Int = 0,
        val worstHit: Double,
        val bestMiss: Double,
        val medianHit: Double,
        val lastThreshold: Double
    ) {
        val total: Int get() = hits + misses + unscored

        /** A step that has never been found is not a step with a bad threshold. */
        val neverFound: Boolean get() = hits == 0

        /**
         * Found, but never by its own picture: every hit came through the tree's words.
         *
         * The picture has not been tested at all, so no verdict about it can be drawn from these
         * attempts - and [worstHit] and [medianHit] are empty on purpose rather than zero-filled.
         */
        val neverScored: Boolean get() = exactHits == 0

        /** The room between the highest miss and the lowest hit. Nothing when either side is empty. */
        val gap: Double get() = if (exactHits == 0 || misses == 0) Double.NaN else worstHit - bestMiss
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
            event = fields["event"]?.trim().orEmpty(),
            account = fields["account"]?.trim().orEmpty(),
            score = fields["score"]?.toDoubleOrNull(),
            second = fields["second"]?.toDoubleOrNull(),
            threshold = fields["threshold"]?.toDoubleOrNull() ?: 0.0,
            outcome = outcome,
            waitedMs = fields["waited"]?.toLongOrNull() ?: 0L,
            fps = fields["fps"]?.toDoubleOrNull() ?: -1.0,
            colour = fields["colour"]?.toDoubleOrNull() ?: -1.0
        )
    }

    /** Every readable attempt in a ledger file's text. */
    fun parseAll(text: String): List<Attempt> =
        text.lineSequence().mapNotNull { parse(it) }.toList()

    /** Folds a step's attempts into the summary a threshold is judged from. */
    fun health(stepId: String, attempts: List<Attempt>): Health? {
        if (attempts.isEmpty()) return null
        val scoredHits = attempts.filter { it.found && it.score != null }
        // Only the hits the matcher scored are measurements. A text hit's 1.0 is written by the
        // runner because the line needs a score, not because a picture produced one.
        val pictureHits = scoredHits.filter { !it.textHit }.map { it.score!! }.sorted()
        val hits = scoredHits.map { it.score!! }.sorted()
        val misses = attempts.filter { it.missed && it.score != null }.map { it.score!! }
        return Health(
            stepId = stepId,
            hits = hits.size,
            exactHits = pictureHits.size,
            textHits = scoredHits.size - pictureHits.size,
            misses = misses.size,
            // Everything that was not a hit and cannot be read as a failure, scored or not: it is
            // counted so the step's history is honest about how much was looked at, and it is kept
            // out of every judgement below.
            unscored = attempts.count { !it.found && (!it.missed || it.score == null) },
            // With no hit there is no floor to stay under, and a 0.0 would read as "any threshold
            // is safe". Zero is the honest answer and every rule below refuses to use it anyway.
            worstHit = pictureHits.firstOrNull() ?: 0.0,
            bestMiss = misses.maxOrNull() ?: 0.0,
            medianHit = if (pictureHits.isEmpty()) 0.0 else pictureHits[pictureHits.size / 2],
            lastThreshold = attempts.lastOrNull { it.threshold > 0.0 }?.threshold ?: 0.0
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
