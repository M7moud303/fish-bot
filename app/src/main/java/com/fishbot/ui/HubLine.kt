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

    /** «<title> — <tab>», or whichever of the two is there, or empty. */
    fun where(title: String, tab: String): String {
        val t = title.trim()
        val g = tab.trim()
        return when {
            t.isNotEmpty() && g.isNotEmpty() -> "$t — $g"
            t.isNotEmpty() -> t
            else -> g
        }
    }

    /** «الصف: <entry>», and « · النقطة عليه» when a dot was there. Empty when the entry is unknown. */
    fun row(entry: String, dot: Boolean): String {
        val e = entry.trim()
        if (e.isEmpty()) return ""
        return "الصف: $e" + if (dot) " · النقطة عليه" else ""
    }
}
