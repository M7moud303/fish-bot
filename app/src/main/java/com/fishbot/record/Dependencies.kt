package com.fishbot.record

/**
 * Prerequisites between events: A can need B done before it, and the runner has to go and do B
 * first, then come back and finish A.
 *
 * How it is expressed when he teaches: as a step inside the event he is teaching, not as a flag.
 * He teaches by doing, so the natural record is "this step is another event" - a [StepKind.REQUIRES]
 * step whose resolver holds the prerequisite's normalised key. A flag would need a separate screen
 * to set it, and there is none.
 *
 * The walk is depth-first with cycle detection and a depth bound. A prerequisite that cannot be
 * resolved is never skipped: the chain is returned by name, because running A half-done is worse
 * than not running it.
 */
object Dependencies {

    /** How deep a chain may go before it is refused. Deeper than this is a taught mistake. */
    const val MAX_DEPTH = 4

    sealed class Resolution {
        /** The order to run in: prerequisites first, the event itself last. */
        data class Order(val keys: List<String>) : Resolution()

        /** A cycle, or a chain deeper than the bound. The chain is reported exactly as walked. */
        data class Cycle(val chain: List<String>) : Resolution()

        /** A prerequisite that is not taught, or not on the screen. Named, never skipped. */
        data class Missing(val event: String, val needs: String) : Resolution()
    }

    /**
     * Resolve [event] against the taught prerequisites and the events that are actually available
     * now. [prerequisites] maps an event key to the keys it needs; [available] is what the screen
     * says can be run.
     */
    fun resolve(
        event: String,
        prerequisites: Map<String, List<String>>,
        available: Set<String>
    ): Resolution {
        val order = ArrayList<String>()
        val onPath = LinkedHashSet<String>()

        fun walk(key: String, depth: Int): Resolution? {
            if (depth > MAX_DEPTH) return Resolution.Cycle(order + key)
            if (key in onPath) return Resolution.Cycle(order + key)
            onPath.add(key)
            for (need in prerequisites[key].orEmpty()) {
                if (need !in available) return Resolution.Missing(key, need)
                walk(need, depth + 1)?.let { return it }
            }
            onPath.remove(key)
            if (key !in order) order.add(key)
            return null
        }

        walk(event, 0)?.let { return it }
        return Resolution.Order(order)
    }

    /** The prerequisite steps inside a taught event. */
    fun prerequisitesOf(steps: List<Step>): List<String> =
        steps.filter { it.kind == StepKind.REQUIRES }.mapNotNull { it.resolver }

    /** The end line for a chain that could not be completed. */
    fun endLine(result: Resolution, event: String): String = when (result) {
        is Resolution.Order -> "تمام: ${result.keys.joinToString(" ثم ")}"
        is Resolution.Cycle -> "الحدث $event لاف على نفسه: ${result.chain.joinToString(" ← ")}"
        is Resolution.Missing -> "الحدث $event محتاج ${result.needs} وهو مش متاح"
    }
}
