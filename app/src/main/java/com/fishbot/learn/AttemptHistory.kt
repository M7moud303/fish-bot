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
    private val TEXT_ROUTE = "text"
    /**
     * The words that mean the runner looked and the picture was not there.
     *
     * "skipped" and "skipped-late" were here and are not any more: nothing writes them, and a skipped step was never
     * a miss - a step that is allowed to be absent is absent, which is its own word and stays unscored. Leaving them
     * here would count a fossil as drift if an old ledger line were ever read again.
     */
    private val MISSES = setOf("timeout", "miss")

    /**
     * Words that say the runner refused to press, rather than that the step was not there.
     *
     * Kept out of [MISSES] and out of the unscored count on purpose: both of those feed judgements -
     * a miss raises a line, and unscored attempts count toward "this step has never been found, the
     * picture is the problem" - and a refusal to guess at a control that appeared twice says nothing
     * about either. It is counted in [Health.refusals] so the day can say how often it happened.
     *
     * The runner writes the refusal as "rejected:ambiguous" and the line carries it as two fields, so
     * the reader rebuilds that welded word - and this set held only the bare one, which no writer has
     * ever produced. Every refusal therefore fell through to [Health.unscored], and two of them with no
     * hits were enough for ThresholdPolicy to ask him to teach the picture again on a screen where the
     * control appears twice: the one fix that cannot help it. Both words are here now, because a
     * ledger written before the fields were split carries the welded one too.
     */
    private val REFUSALS = setOf(RunLedger.AMBIGUOUS, "rejected:${RunLedger.AMBIGUOUS}")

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
        /**
         * Whether this attempt was the step's to fail: true, false when the phone caused it, null when the line
         * predates the field. A phone-caused attempt is not evidence about the step and is dropped before anything
         * is judged from it - see [health].
         */
        val blame: Boolean? = null,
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
         * The ledger's attempt line does write it: RunLedger:191 writes `acct=`, and the reader below asks
         * for `acct` first with `account` as the fallback for lines already on his phone. This doc said the
         * opposite - that nothing wrote the field and it was empty on every line - which is the conclusion
         * that once hid the real bug: the reader asked for `account`, nothing wrote it, the filter narrowed
         * nothing, and a row played on two accounts was reviewed as one row's history.
         *
         * The rule it was reaching for is worth keeping, and it is the reader's: a reader that needs this
         * field must not invent a filter that silently does nothing. What it must not do is assert that the
         * writer is absent without reading it - a key named in a KDoc has a writer somewhere, and that is
         * where to look.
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
        val missed: Boolean get() = outcome in MISSES && blame != false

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

        /**
         * Found, but never by its own picture: every hit came through the tree's words.
         *
         * The picture has not been tested at all, so no verdict about it can be drawn from these
         * attempts - and [worstHit] is empty on purpose rather than zero-filled.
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
        // The outcome word and its route are written as two fields (outcome=found route=text), and
        // this reader kept only the word: a text hit came back as outcome "found", so `textHit` was
        // false for every new line and its synthetic 1.0 was averaged in as a picture's score - the
        // exact flattery the reader exists to prevent. Lines already on his phone carry the welded
        // form, so both shapes are read here.
        val word = fields["outcome"]?.takeIf { it.isNotBlank() } ?: return null
        val route = fields["route"]?.trim().orEmpty()
        val outcome = if (route.isBlank() || route == "-") word else "$word:$route"
        return Attempt(
            stepId = id,
            event = fields["event"]?.trim().orEmpty(),
            // acct is the key RunLedger.line actually writes (RunLedger.kt:191), and this reader asked
            // for "account", which nothing writes - so every attempt line carried the account and the
            // one reader that wants it threw it away, RowReview never narrowed, and a row played on two
            // accounts was reviewed as one row's history. The fixture agreed with the reader because it
            // wrote the same wrong key, which is how it stayed invisible. "account" is kept as the
            // legacy fallback for lines already on his phone.
            account = (fields["acct"] ?: fields["account"])?.trim().orEmpty(),
            score = fields["score"]?.toDoubleOrNull(),
            second = fields["second"]?.toDoubleOrNull(),
            threshold = fields["threshold"]?.toDoubleOrNull() ?: 0.0,
            outcome = outcome,
            // Silence is not a verdict: only an explicit 0 marks an attempt as the phone's.
            blame = when (fields["blame"]) { "1" -> true; "0" -> false; else -> null },
            waitedMs = fields["waited"]?.toLongOrNull() ?: 0L,
            fps = fields["fps"]?.toDoubleOrNull() ?: -1.0,
            colour = fields["colour"]?.toDoubleOrNull() ?: -1.0
        )
    }

    /** Every readable attempt in a ledger file's text. */
    fun parseAll(text: String): List<Attempt> =
        text.lineSequence().mapNotNull { parse(it) }.toList()

    /** Folds a step's attempts into the summary a threshold is judged from. */
    fun health(stepId: String, attempts: List<Attempt>, budgetMs: Long = 0L): Health? {
        // Only attempts that were the step's to fail are evidence about the step. A step that timed out while the
        // phone had no network, or another app was in front, says nothing about its picture - and a tuner that read
        // it as a miss would tighten the matcher until every step timed out. Dropped here, once, rather than in each
        // rule below, so no future rule can forget to drop it.
        val evidence = attempts.filter { it.blame != false }
        if (evidence.isEmpty()) return null
        val scoredHits = evidence.filter { it.found && it.score != null }
        // Only the hits the matcher scored are measurements. A text hit's 1.0 is written by the
        // runner because the line needs a score, not because a picture produced one.
        val pictureHits = scoredHits.filter { !it.textHit }.map { it.score!! }.sorted()
        val hits = scoredHits.map { it.score!! }.sorted()
        val misses = evidence.filter { it.missed && it.score != null }.map { it.score!! }
        // How long the hits took to appear: the number the budget is argued from.
        val waits = evidence.filter { it.found }.map { it.waitedMs }.sorted()
        val p90 = if (waits.isEmpty()) 0L else waits[((waits.size * 9 + 9) / 10 - 1).coerceIn(0, waits.size - 1)]
        // A timeout is late when it waited most of what this step is known to need, or most of the
        // budget it ran with: either is evidence that the wait ran out, not that the picture was absent.
        val lateFloor = listOf(p90 * 3 / 5, budgetMs * 3 / 5).filter { it > 0L }.minOrNull() ?: Long.MAX_VALUE
        val late = evidence.count {
            (it.outcome == "timeout" || it.outcome == "late") && it.waitedMs >= lateFloor
        }
        return Health(
            stepId = stepId,
            hits = hits.size,
            exactHits = pictureHits.size,
            textHits = scoredHits.size - pictureHits.size,
            misses = misses.size,
            // Everything that was not a hit and cannot be read as a failure, scored or not: it is
            // counted so the step's history is honest about how much was looked at, and it is kept
            // out of every judgement below.
            unscored = evidence.count { !it.found && !it.refused && (!it.missed || it.score == null) },
            // With no hit there is no floor to stay under, and a 0.0 would read as "any threshold
            // is safe". Zero is the honest answer and every rule below refuses to use it anyway.
            worstHit = pictureHits.firstOrNull() ?: 0.0,
            bestMiss = misses.maxOrNull() ?: 0.0,
            lastThreshold = evidence.lastOrNull { it.threshold > 0.0 }?.threshold ?: 0.0,
            p90Wait = p90,
            lateTimeouts = late,
            refusals = evidence.count { it.refused }
        )
    }

    /**
     * Every step's health from a whole ledger, keyed by step id.
     *
     * [budgetOf] is the wait the step actually runs with ([com.fishbot.learn.WaitBudget.effective]), and it is not
     * optional decoration: the late-timeout floor is built from the hits' own p90 and from this number, and a step
     * that never hit has no p90 at all. Without it both terms were 0, the floor became Long.MAX_VALUE, and
     * [Health.lateTimeouts] could not be anything but 0 - a count that says "no timeout was late" on every step on
     * his phone, however late they were.
     */
    fun healthOf(attempts: List<Attempt>, budgetOf: (String) -> Long = { 0L }): Map<String, Health> {
        val out = LinkedHashMap<String, Health>()
        for ((stepId, group) in attempts.groupBy { it.stepId }) {
            health(stepId, group, budgetOf(stepId))?.let { out[stepId] = it }
        }
        return out
    }
}
