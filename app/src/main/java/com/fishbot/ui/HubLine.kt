package com.fishbot.ui

/**
 * Where a row sits in the game's own hub window, said to him in one line.
 *
 * The block is stored on the row (title, tab, entry, dot) and until now nothing on screen ever
 * printed it: he taught a row inside a tab of a window and the app kept the tab to itself. A row
 * without the block is a row taught before any of this existed, and it says nothing - the page he
 * already knows, unchanged.
 *
 * Every part is optional because the block can be partial: a session that caught the window's title
 * and not the tab, or the entry and not the dot. What is missing is left out rather than shown as an
 * empty gap, and the two functions return empty when there is nothing to say.
 */
object HubLine {

    /**
     * «<title> — <tab>», or whichever of the two is there, or empty - and the day it was learned.
     *
     * The first two are present tense and the entry line beside them is already past tense («النقطة
     * عليه»), so the section contradicted itself about time in two adjacent lines: it showed a position
     * as though it were still true. His own correction is that events move, so the day is part of the
     * claim. A row taught before the field existed has no day, and then the line is exactly what it was.
     */
    fun where(title: String, tab: String, taughtAt: Long = 0L): String {
        val t = title.trim()
        val g = tab.trim()
        val place = when {
            t.isNotEmpty() && g.isNotEmpty() -> "$t — $g"
            t.isNotEmpty() -> t
            else -> g
        }
        val learned = learned(taughtAt)
        return when {
            place.isEmpty() -> learned
            learned.isEmpty() -> place
            else -> "$place · $learned"
        }
    }

    /**
     * «اتعلم <day> <month>», or empty for a row that never recorded one.
     *
     * The month names are listed rather than formatted: the sentence is Arabic and the day-month pair is
     * the only part of it that comes from the clock, so it stays one shape on every phone and in a test.
     */
    fun learned(taughtAt: Long): String {
        if (taughtAt <= 0L) return ""
        val day = try {
            val c = java.util.Calendar.getInstance().apply { timeInMillis = taughtAt }
            c.get(java.util.Calendar.DAY_OF_MONTH)
        } catch (e: Throwable) {
            return ""
        }
        val month = try {
            val c = java.util.Calendar.getInstance().apply { timeInMillis = taughtAt }
            MONTHS[c.get(java.util.Calendar.MONTH)]
        } catch (e: Throwable) {
            return ""
        }
        return "اتعلم $day $month"
    }

    private val MONTHS = listOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
    )

    /** «الصف: <entry>», and « · النقطة عليه» when a dot was there. Empty when the entry is unknown. */
    fun row(entry: String, dot: Boolean): String {
        val e = entry.trim()
        if (e.isEmpty()) return ""
        return "الصف: $e" + if (dot) " · النقطة عليه" else ""
    }
}
