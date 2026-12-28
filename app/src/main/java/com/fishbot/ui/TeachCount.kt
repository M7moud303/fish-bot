package com.fishbot.ui

/**
 * How many steps a teach kept, and how many presses it took to get them.
 *
 * A teach that lost presses to frames the recorder never got saves short, and the page used to show
 * only the step count - «14 خطوة» for a fourteen-step save of a seventeen-press teach, which is the
 * same words as a complete fourteen-step event. A number on that page must never make a short
 * recording look complete.
 *
 * A clean teach shows the count alone: there is nothing to explain. A deliberate double tap does not
 * read as a loss, because a step that tapped twice carries its own taps and the two totals balance -
 * so the difference is only ever shown when it is real.
 */
object TeachCount {

    fun of(steps: Int, presses: Int): String {
        val safeSteps = steps.coerceAtLeast(0)
        // Old rows carry no press count, and a press count at or under the steps kept means nothing
        // was lost: a merged step accounts for its own taps.
        // Both counts go through Steps: this built its own count and read «2 خطوة» - the exact
        // sentence the shared rule exists to kill - and its test never tried one or two.
        if (presses <= safeSteps) return Steps.of(safeSteps)
        return Steps.of(safeSteps) + " من " + presses + " ضغطة"
    }
}
