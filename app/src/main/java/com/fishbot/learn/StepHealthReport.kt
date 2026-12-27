package com.fishbot.learn

/**
 * How many of his steps still match, said as one line.
 *
 * After a game update the app can tell that one step's picture changed - the edge route sees the
 * outline and offers to re-cut it - but it cannot tell him the size of the problem: whether one step
 * broke or twenty did. That number is already in the ledger: every attempt carries the score it got
 * and the threshold it ran at, and [AttemptHistory.health] folds those into a per-step picture. This
 * turns that picture into a verdict per step and a count, and nothing else: no new file is written, no
 * threshold is moved, and no step is called broken on evidence that does not exist.
 *
 * The three verdicts are deliberately narrow.
 *
 * [Verdict.CHANGED] needs attempts that actually produced a score, none of which found the step, and
 * a best score that never came within [NEAR] of the threshold. A step that only ever timed out without
 * scoring has proved nothing about its picture, so it is [Verdict.UNTRIED], not broken - a timeout is
 * a slow phone as often as it is a changed picture.
 *
 * [Verdict.SHAKY] is a step that is found sometimes and not others, or whose best miss came within
 * [NEAR] of the threshold. It is worth looking at and it is not a broken picture.
 *
 * [Verdict.OK] is everything else, including a step that has never been tried.
 */
object StepHealthReport {

    /** How close a miss may come to the threshold before it stops being "a different picture". */
    const val NEAR = 0.05

    /** How many scored attempts a step needs before its silence counts as evidence. */
    const val ENOUGH = 3

    enum class Verdict {
        /** Found, with room to spare. */
        OK,

        /** Scored attempts, none found, and none of them near the threshold: the picture is not there. */
        CHANGED,

        /** Found sometimes, or missed by a hair: worth a look, not a broken picture. */
        SHAKY,

        /** No scored attempt yet, so the report has nothing to say about it. */
        UNTRIED
    }

    data class Line(
        val stepId: String,
        val verdict: Verdict,
        /** The best score any attempt got, or -1 when no attempt was scored. */
        val best: Double,
        /** The threshold the step runs at, as the last attempt recorded it. */
        val threshold: Double
    )

    data class Report(
        val lines: List<Line>,
        /** Steps that are not matching their picture any more. */
        val changed: Int,
        val shaky: Int,
        val ok: Int,
        val untried: Int
    ) {
        val total: Int get() = lines.size

        /** True when there is nothing to say: no step has lost its picture. */
        val nothingChanged: Boolean get() = changed == 0

        /**
         * The one line for the page, or empty when there is nothing worth saying.
         *
         * It counts steps that are not matching, never steps that were not tried: a step he has not
         * played since the update is not a broken step, and saying so would send him to re-teach
         * things that are fine.
         */
        fun line(): String {
            if (changed == 0) return ""
            val of = if (total > 0) "$changed من $total خطوة" else "$changed خطوة"
            return "$of مش بتتطابق بعد التحديث"
        }

        /** The steps themselves, in the order they were given. */
        fun changedSteps(): List<String> = lines.filter { it.verdict == Verdict.CHANGED }.map { it.stepId }
    }

    /** One verdict per step, from what the ledger's attempts say about it. */
    fun of(health: Map<String, AttemptHistory.Health>): Report {
        val lines = ArrayList<Line>(health.size)
        var changed = 0
        var shaky = 0
        var ok = 0
        var untried = 0
        for ((stepId, h) in health) {
            val scored = h.hits + h.misses
            val best = when {
                h.hits > 0 -> h.worstHit
                h.misses > 0 -> h.bestMiss
                else -> -1.0
            }
            val verdict = when {
                // Nothing was ever scored: a timeout that never said how near it came is a slow
                // phone as often as it is a changed picture.
                scored == 0 -> Verdict.UNTRIED
                // Found, and found with room: the picture still works.
                h.hits > 0 && h.misses == 0 -> Verdict.OK
                h.hits > 0 && h.worstHit - h.bestMiss >= NEAR -> Verdict.OK
                h.hits > 0 -> Verdict.SHAKY
                // Never found. It is only a changed picture if enough scored attempts agree and none
                // of them came near the threshold.
                scored < ENOUGH -> Verdict.UNTRIED
                h.bestMiss < h.lastThreshold - NEAR -> Verdict.CHANGED
                else -> Verdict.SHAKY
            }
            when (verdict) {
                Verdict.CHANGED -> changed++
                Verdict.SHAKY -> shaky++
                Verdict.OK -> ok++
                Verdict.UNTRIED -> untried++
            }
            lines.add(Line(stepId, verdict, best, h.lastThreshold))
        }
        return Report(lines, changed, shaky, ok, untried)
    }
}
