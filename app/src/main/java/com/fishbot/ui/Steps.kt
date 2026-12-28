package com.fishbot.ui

/**
 * Steps counted in Arabic, said properly, in one place.
 *
 * The rule is written in three places, not one: BrowsePage and HomeActivity still carry their own
 * copies and between them they are called from fourteen sites, while this object has one caller -
 * the teach toast. So a sentence here about "one place" would be false, and the copies are the ones
 * that decide what he reads on the pages. Routing those fourteen sites through this object is the
 * change that would make the sentence true; until it lands, this file is the smallest copy.
 *
 * Arabic counts a dual and changes its plural at eleven, so the four forms are:
 * «خطوة واحدة», «خطوتين», «3 خطوات» up to ten, and «11 خطوة» from eleven up.
 */
object Steps {

    fun of(n: Int): String = when {
        n == 1 -> "خطوة واحدة"
        n == 2 -> "خطوتين"
        n in 3..10 -> "$n خطوات"
        else -> "$n خطوة"
    }
}
