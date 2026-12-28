package com.fishbot.ui

/**
 * Steps counted in Arabic, said properly, in one place.
 *
 * The rule was written three times: BrowsePage and HomeActivity each carried a copy and between them
 * they decided what he reads on every page, while this object had one caller. Both copies are gone
 * and every count goes through here, so the four forms cannot drift apart.
 *
 * Arabic counts a dual and changes its plural at eleven: «خطوة واحدة», «خطوتين», «3 خطوات» up to ten,
 * and «11 خطوة» from eleven up.
 */
object Steps {

    fun of(n: Int): String = when {
        n == 1 -> "خطوة واحدة"
        n == 2 -> "خطوتين"
        n in 3..10 -> "$n خطوات"
        else -> "$n خطوة"
    }
}
