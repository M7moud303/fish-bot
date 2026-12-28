package com.fishbot.record

/**
 * The number a new teach gets, chosen so it cannot land on a name that is already there.
 *
 * The name was `"حدث " + events.size + 1`, which is the count of events, not a free number. Delete «حدث 3»
 * of five and the next teach computes 5 again and reuses a live name. The store keys an event's shared
 * copy by its normalised name, so the second «حدث 5» overwrites the first one's shared file while the
 * first one's account copy stays behind under its own id: two stores that disagree, and two rows wearing
 * one name in the list.
 *
 * Smallest free number, not count plus one: a gap is reused, and a name he typed himself never blocks a
 * number, because only the «حدث N» shape is counted.
 */
object EventNames {

    /** The prefix every generated event name wears. */
    private const val PREFIX = "حدث "

    /** The smallest number that no event in [names] already wears. */
    fun nextNumber(names: List<String>): Int {
        val used = names.mapNotNull { number(it) }.toSet()
        var candidate = 1
        while (candidate in used) candidate++
        return candidate
    }

    /** The number in a name of the form «حدث N», or null for anything else. */
    fun number(name: String): Int? {
        val trimmed = name.trim()
        if (!trimmed.startsWith(PREFIX)) return null
        return trimmed.removePrefix(PREFIX).trim().toIntOrNull()
    }
}
