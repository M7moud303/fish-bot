package com.fishbot.learn

import com.fishbot.learn.AttemptHistory.Attempt

/**
 * How long a step should be given, argued from how long it actually took.
 *
 * A step's timeout is `(waited + 8000).coerceIn(8000, 60000)` at teach time and never written again:
 * nothing in the row and nothing on the page can change it. So a step taught in a hurry is given eight
 * seconds, times out on a busy phone, retries, and stops - and three runs bench the event with a reason
 * that blames the event for the app's impatience. The ledger has carried `waited=` on every attempt
 * since it was written, and nothing read it.
 *
 * Two rules decide what may be proposed, and both are in the commit that added this file:
 *
 * - **An unbounded wait is not a fix.** A bot that waits forever never stops, and the frame watchdog,
 *   the tap gate and the run-too-long stop all assume a wait is bounded. So every proposal lands
 *   inside [FLOOR_MS] and [CEILING_MS], and one run moves the number by at most [MAX_STEP_MS].
 * - **A step that is gone is not a step that is slow.** The clock cannot tell a screen that arrived
 *   late from a screen that never arrived; the score can. Only misses whose best score came within
 *   [LATE] of the line count as evidence that the screen was late, and a step with none of those is
 *   left alone however long its misses ran.
 *
 * The ordering is the other half of the finding: when a step qualifies for both a longer wait and a
 * lower threshold, the wait comes first and the threshold proposal is withheld for that run. A
 * threshold lowered to survive a slow phone is a threshold lowered onto a picture that was never the
 * problem, and the next run would have to raise it back.
 *
 * Nothing here writes. It returns proposals; a person accepts one and the store applies it.
 */
object TimeoutPolicy {

    /** Never under eight seconds: the teach-time default is a reasonable first guess. */
    const val FLOOR_MS = 8_000L

    /** And never past a minute: past that the run is not waiting for a screen, it is stuck. */
    const val CEILING_MS = 60_000L

    /** One run moves a timeout by at most this much: a step, not a jump. */
    const val MAX_STEP_MS = 6_000L

    /** A change smaller than this is not worth his attention. */
    const val MIN_CHANGE_MS = 1_000L

    /** Below this many real hits there is no "normal" to protect, only noise. */
    const val MIN_HITS = 5

    /** Hits this close to the limit are the step running out of room, not the step being slow. */
    const val NEAR_MS = 2_000L

    /** How much room a raised limit leaves above the slowest hit. */
    const val MARGIN_MS = 2_000L

    /**
     * A miss this close to the threshold was the screen arriving late, not the picture being wrong.
     *
     * Smaller than [ThresholdPolicy.NEAR], and for a different question: this is one frame short of
     * the line, not a reskin.
     */
    const val LATE = 0.03

    /**
     * What a step's attempts say about its clock.
     *
     * [slowestHitMs] is the longest a real hit took - the number a timeout has to clear. [lateMisses]
     * counts the misses whose best score came within [LATE] of the line: the ones the clock may be
     * blamed for.
     */
    data class Waits(
        val stepId: String,
        val hits: Int,
        val slowestHitMs: Long,
        val misses: Int,
        val lateMisses: Int,
        val bestMiss: Double,
        val threshold: Double
    )

    /** One suggested timeout, with the sentence he will read beside it. */
    data class Proposal(val stepId: String, val fromMs: Long, val toMs: Long, val because: String)

    /**
     * What the waits support: a longer wait, or nothing - and whether a threshold proposal for the
     * same step has to wait for this one.
     *
     * [withholdsThreshold] is set whenever a wait is proposed, because the two changes answer the same
     * evidence and the wait is the one that explains it.
     */
    data class Verdict(val proposal: Proposal?, val withholdsThreshold: Boolean, val because: String)

    /** The waits of one step, from its attempts. */
    fun waitsOf(stepId: String, attempts: List<Attempt>, threshold: Double): Waits {
        val hits = attempts.filter { it.found && it.score != null }
        val misses = attempts.filter { it.missed && it.score != null }
        val late = misses.filter { (it.score ?: 0.0) >= threshold - LATE }
        return Waits(
            stepId = stepId,
            hits = hits.size,
            slowestHitMs = hits.maxOfOrNull { it.waitedMs } ?: 0L,
            misses = misses.size,
            lateMisses = late.size,
            bestMiss = misses.maxOfOrNull { it.score ?: 0.0 } ?: 0.0,
            threshold = threshold
        )
    }

    /** What the waits support, judged against the timeout the step runs with today. */
    fun judge(waits: Waits, currentMs: Long): Verdict {
        if (waits.hits < MIN_HITS) {
            return Verdict(
                null,
                false,
                "محتاج $MIN_HITS مرة اتلاقت على الأقل، عندنا ${waits.hits}"
            )
        }
        if (waits.lateMisses == 0) {
            // The misses were nowhere near the line: the screen was not late, it was not the step.
            return Verdict(
                null,
                false,
                "اللي فات كان بعيد عن الحد (أعلى miss ${ThresholdPolicy.pct(waits.bestMiss)}) — الوقت مش هو المشكلة"
            )
        }
        if (waits.slowestHitMs < currentMs - NEAR_MS) {
            // Every hit landed well inside the limit: there is room already, and a longer wait would
            // only make a step that never appears take longer to say so.
            return Verdict(
                null,
                false,
                "أبطأ مرة اتلاقت كانت عند ${sec(waits.slowestHitMs)} ثانية — الحد الحالي كفاية"
            )
        }
        val from = currentMs.coerceIn(FLOOR_MS, CEILING_MS)
        val to = minOf(waits.slowestHitMs + MARGIN_MS, from + MAX_STEP_MS, CEILING_MS)
        if (to < from + MIN_CHANGE_MS) {
            return Verdict(
                null,
                false,
                "الحد الحالي ${sec(from)} ثانية كفاية على اللي شفناه"
            )
        }
        return Verdict(
            Proposal(
                stepId = waits.stepId,
                fromMs = from,
                toMs = to,
                because = "ارفع الوقت من ${sec(from)} ثانية لـ${sec(to)} ثانية — أبطأ مرة اتلاقت كانت عند ${sec(waits.slowestHitMs)}"
            ),
            withholdsThreshold = true,
            because = ""
        )
    }

    /** Seconds as he reads them: 8000 is «8», 9900 is «9.9». */
    fun sec(ms: Long): String {
        val whole = ms / 1000
        val tenth = (ms % 1000) / 100
        return if (tenth == 0L) "$whole" else "$whole.$tenth"
    }
}
