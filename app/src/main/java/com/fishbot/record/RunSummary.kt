package com.fishbot.record

/**
 * The one line a finished loop leaves behind, in the three facts he can act on.
 *
 * The end line was outcome-only: every event's result and the reason the loop stopped. That answers "what
 * happened", and it does not answer the two questions he actually asks - how much did it do, and how long was
 * the phone busy. This is those, in one line: entries made, minutes spent, and how many gold tickets the guard
 * refused.
 *
 * What it will not do:
 *
 *  - count what the app earned. The game's drops are not readable here, and a yield the app cannot see is
 *    exactly the plausible-but-wrong number this app refuses everywhere else. It counts what it did.
 *  - turn a missing number into a zero. A figure the caller cannot supply is left out of the line rather
 *    than written as صفر, because «صفر تذاكر» and «nobody counted the tickets» are different facts.
 */
object RunSummary {

    /**
     * The line: «٣ أحداث · ١٤ دقيقة · صفر تذاكر».
     *
     * [tickets] is null when nothing counted them - the segment is then dropped, not written as a zero.
     * [elapsedMs] is negative when the caller does not know how long the loop ran, and that segment goes too.
     */
    fun line(entries: Int, elapsedMs: Long, tickets: Int?): String {
        val parts = ArrayList<String>(3)
        parts.add(count(entries, "حدث", "حدثين", "أحداث"))
        if (elapsedMs >= 0L) {
            val minutes = elapsedMs / 60_000L
            parts.add(count(minutes.toInt(), "دقيقة", "دقيقتين", "دقايق"))
        }
        if (tickets != null) {
            parts.add(if (tickets == 0) "صفر تذاكر" else count(tickets, "تذكرة", "تذكرتين", "تذاكر"))
        }
        return parts.joinToString(" · ")
    }

    /**
     * A count with the word that goes with it, the way it is said: one, two, three to ten, and the singular
     * again from eleven.
     */
    private fun count(n: Int, one: String, two: String, many: String): String = when {
        n == 0 -> "صفر " + many
        n == 1 -> one
        n == 2 -> two
        n in 3..10 -> digits(n) + " " + many
        else -> digits(n) + " " + one
    }

    /** Western digits as the Arabic-Indic ones the rest of his lines use. */
    private fun digits(n: Int): String {
        val out = StringBuilder()
        for (c in n.toString()) {
            out.append(if (c in '0'..'9') ('٠' + (c - '0')) else c)
        }
        return out.toString()
    }
}
