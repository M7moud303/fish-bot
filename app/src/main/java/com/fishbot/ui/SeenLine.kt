package com.fishbot.ui

/**
 * Whether a row has gone quiet, and for how long.
 *
 * The scan returns the members it could not find and the runner logs «مش موجود النهارده» for that
 * run, but nothing was kept - so a row for an event the game retired looked exactly like one that was
 * merely not offered this morning. With the last-seen day on the row, the difference is one line.
 *
 * A row that has never been seen says nothing: the app does not know, and silence is the honest
 * answer to a question it cannot answer. So does a row seen within the last couple of days, because a
 * rotation is not a retirement.
 */
object SeenLine {

    /**
     * How many days of silence before the line appears.
     *
     * Three, and it is a judgement rather than a measurement: a daily rotation can miss a member for
     * two days running, and a line that appears that fast would teach him to ignore it.
     */
    const val QUIET_DAYS = 3

    fun of(daysSinceSeen: Int?): String {
        if (daysSinceSeen == null) return ""
        if (daysSinceSeen < QUIET_DAYS) return ""
        // Arabic counts a dual and changes its plural at eleven, the same rule as the step count.
        val days = if (daysSinceSeen in 3..10) "$daysSinceSeen أيام" else "$daysSinceSeen يوم"
        return "مش ظاهر من $days"
    }
}
