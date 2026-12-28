package com.fishbot.ui

/**
 * Which of a hub column's rows may be taught, and what rectangle to store for each.
 *
 * The hub's column is a list of entries with a red dot in its left gutter and a red banner over
 * whichever entry is selected. Three things about it decide the rectangle, and all three were read
 * off his own frames rather than assumed:
 *
 * - the column is clipped at the panel's bottom edge, so the last row can be drawn to its first line
 *   only. A half row looks exactly like an entry with no dot and no banner, and storing one teaches a
 *   picture of half an entry;
 * - the dot lives in the gutter, outside the text, so a rectangle that starts at the text can never
 *   see it;
 * - a selected row is deeper than its neighbours when its label wraps, so a row's height says nothing
 *   about the rows around it and nothing here computes a pitch.
 *
 * This is geometry only: it takes rectangles and returns the ones worth teaching, extended into the
 * gutter. Where the rectangles come from - the accessibility tree or a picture - does not change it.
 */
object HubRect {

    /** A rectangle in the frame's own pixels. */
    data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val height: Int get() = bottom - top
    }

    /**
     * The rows that are whole, each widened by [gutter] on the left.
     *
     * A row is whole when it is at least [minFraction] of the column's median row height. The median
     * rather than the mean, because one wrapped row or one clipped row must not decide it - and only
     * rows that are too short are dropped, so a wrapped row that is taller than the rest stays.
     *
     * And a row that reaches [bottomEdge] is dropped whatever its height: the clip is the panel's own edge, not a
     * short row. On his two frames the half row keeps 55 and 56 of its 66 pixels - 0.83 and 0.85 of the median, four
     * times the floor - so the height test alone cannot see it. The cream interior ends at y=505 on both frames, the
     * clipped rows end exactly there, and the last whole row ends at 449 and 450, so the two tests do not overlap.
     */
    fun teachable(rows: List<Box>, gutter: Int, bottomEdge: Int, minFraction: Double = 0.6): List<Box> {
        val measured = rows.filter { it.height > 0 && it.right > it.left }
        if (measured.isEmpty()) return emptyList()
        val median = medianOf(measured.map { it.height })
        val floor = median * minFraction
        return measured
            .filter { it.height >= floor && it.bottom < bottomEdge - 2 }
            .map { it.copy(left = (it.left - gutter).coerceAtLeast(0)) }
    }

    /** The middle height, or the lower of the two middles: either is a fine yardstick for "too short". */
    private fun medianOf(values: List<Int>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid].toDouble()
        else (sorted[mid - 1] + sorted[mid]) / 2.0
    }
}
