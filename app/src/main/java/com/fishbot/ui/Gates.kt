package com.fishbot.ui

/**
 * The four things a start needs, counted before the first one is fixed.
 *
 * Every one of them used to be discovered by pressing تشغيل and being refused, one screen at a time,
 * with nothing saying how many were left. A fresh install therefore cost four trips out of the app
 * and back with no idea how long the walk was, and the teach path goes through the same chain, so it
 * was the first thing he met either way.
 *
 * The list is in the order the gates run, so the count he is given is the count he will actually
 * meet: fixing the first one leads to the second, not to a surprise.
 */
object Gates {

    /** One gate: what it is called in a sentence, and whether it is shut right now. */
    data class Gate(val name: String, val shut: Boolean)

    /**
     * The line that goes in front of a refusal, or empty when there is nothing to count.
     *
     * One shut gate is the ordinary case: the refusal already names it and says where to fix it, and
     * a count of one would be noise on every single press. Two or more and the sentence says how
     * many, which ones, and that they go one at a time - because the press that follows opens only
     * the first of them, and he should know that before he starts.
     */
    fun summary(gates: List<Gate>): String {
        val closed = gates.filter { it.shut }
        if (closed.size < 2) return ""
        return "مقفول " + closed.size + ": " + closed.joinToString("، ") { it.name } + " — واحدة واحدة. "
    }
}
