package com.fishbot.ui

/**
 * The run's own sentence, read back to the places that have no room for all of it.
 *
 * The runner composes «حدث X • خطوة 7 من 20», and on a miss it adds its tail:
 * « · مش لاقي (أحسن 0.71)». That sentence is written in one place and it stays there - this file
 * does not write a second version of it, it only takes the part that names the step, because the
 * bubble's panel is 212dp wide and a miss tail runs off it.
 *
 * The prefix «خطوة i من N» is the part he needs while a long run is going: it is what tells him how
 * far through it he is. Everything before it («حدث X • ») is already on the page he started from.
 */
object RunLine {

    /**
     * «خطوة 7 من 20» out of the runner's sentence, or the sentence itself when it does not carry a
     * step - an unchanged format must never make the line disappear.
     */
    fun stepOnly(flow: String): String {
        val at = flow.indexOf(STEP)
        if (at < 0) return flow
        val tail = flow.indexOf(" · ", at)
        return (if (tail < 0) flow.substring(at) else flow.substring(at, tail)).trim()
    }

    private const val STEP = "خطوة"
}
