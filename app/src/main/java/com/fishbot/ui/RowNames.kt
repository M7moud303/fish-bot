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

    /**
     * The question the duplicate check asks, not the name that gets stored.
     *
     * He types the name off the game's window, so the same words arrive written differently: another alef, a ta
     * marbuta where the first typing had a ha, a final ya where it had an alef maqsura, a tatweel or a haraka he
     * did not mean to include, the digits of his keyboard instead of the game's. Every one of those is the row he
     * already has, and asking a question that says otherwise is how a second row appears that the run cannot tell
     * from the first.
     *
     * So: alef forms to a bare alef, alef maqsura to ya, ta marbuta to ha, tatweel and the harakat and the
     * directional marks dropped, both Arabic-Indic digit sets to ASCII, Latin case folded, then trimmed and with
     * runs of spaces collapsed - which is what this did before and still does last.
     */
    private fun normalize(name: String): String {
        val folded = StringBuilder(name.length)
        for (ch in name) {
            val c: Char? = when (ch) {
                // Alef with hamza above, below, with a madda, and the wasla form.
                '\u0622', '\u0623', '\u0625', '\u0671' -> '\u0627'
                // Alef maqsura, which his keyboard and the game write either way.
                '\u0649' -> '\u064A'
                // Ta marbuta and ha: the same word, two spellings.
                '\u0629' -> '\u0647'
                // Tatweel, the harakat and the marks that carry no word: nothing to compare.
                '\u0640' -> null
                in '\u064B'..'\u0652' -> null
                '\u0653', '\u0654', '\u0655', '\u0670' -> null
                '\u061C', '\u200E', '\u200F' -> null
                in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
                in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
                else -> ch
            }
            if (c != null) folded.append(c)
        }
        return folded.toString().lowercase().trim().replace(Regex("\\s+"), " ")
    }
}
