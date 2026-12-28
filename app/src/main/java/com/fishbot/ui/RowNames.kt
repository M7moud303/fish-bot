package com.fishbot.ui

/**
 * Whether two row names are the same row.
 *
 * The app asks him to type the name he reads off the game's window, and a name typed twice off a
 * screenshot differs by a space far more often than it means a second row. Two rows with one name are
 * not a cosmetic problem: the run finds a row by matching that name on screen, so two of them are two
 * rows the app cannot tell apart - and the one that runs is whichever the list happened to return.
 *
 * Nothing here changes the name that gets stored: the row keeps the words he typed, spaces and all.
 * This only decides whether those words already belong to a row.
 */
object RowNames {

    fun same(a: String, b: String): Boolean = normalize(a) == normalize(b)

    /** Trimmed, with runs of spaces collapsed to one: the difference a second typing makes. */
    private fun normalize(name: String): String =
        name.trim().replace(Regex("\\s+"), " ")
}
