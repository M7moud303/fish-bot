package com.fishbot.record

/**
 * Whether a step is fragile: its picture scores under the bar it was taught at.
 *
 * The rule was measured against the first score ever seen rather than against the bar, so a step that scored
 * 0.94 once and 0.88 ever after was called fragile for dropping 0.06 - while 0.88 was still comfortably above
 * the 0.86 bar it plays at. And nothing ever cleared the flag: a step that recovered, or that was repaired
 * and now scores clean, wore «هش» for the rest of its life, which is the one label that tells him to re-teach
 * a step that is working.
 *
 * Two rules, both against the bar:
 *  - at or above the threshold the step is not fragile, and a flag that is there comes off;
 *  - under the threshold it is fragile, once.
 *
 * `seen` is the best score the step reached while it was not fragile - never the first one, which a bad
 * afternoon could fix for ever.
 *
 * Pure, so the rule can be run on its own: the two writers that keep it on disk need a Context.
 */
object Fragility {

    /** What should be written for a step after a score, or null when nothing changes. */
    data class After(val seen: Double, val fragile: Boolean, val anchor: String)

    /**
     * The step's state after [score].
     *
     * @param seen the best score recorded so far, or a negative number when none was
     * @param fragile whether the step carries the flag now
     * @param threshold the bar this step's picture is played at
     */
    fun after(seen: Double, fragile: Boolean, anchor: String, score: Double, threshold: Double): After? {
        if (score >= threshold) {
            val best = if (seen < 0.0 || score > seen) score else seen
            val clearing = fragile || anchor.isNotBlank()
            if (!clearing && best == seen) return null
            return After(best, false, "")
        }
        // Under the bar: fragile, once. A step that already carries the flag has nothing new to say.
        if (fragile) return null
        val best = if (seen < 0.0) -1.0 else seen
        return After(best, true, note(best, score, threshold))
    }

    /** The sentence under the step: what it scored, and the bar it did not reach. */
    fun note(seen: Double, score: Double, threshold: Double): String {
        val from = if (seen > 0.0) "من ${(seen * 100).toInt()}% لـ" else ""
        return "الدرجة نزلت ${from}${(score * 100).toInt()}% — تحت الحد ${(threshold * 100).toInt()}%، خطوة هشة"
    }
}
