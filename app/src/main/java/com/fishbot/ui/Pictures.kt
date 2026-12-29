package com.fishbot.ui

/**
 * Pictures counted in Arabic, said properly, in one place.
 *
 * The gallery said «%d صورة» whatever the number was, so two pictures read «2 صورة» and five read
 * «5 صورة» - the rule Steps already keeps for steps, broken for the other thing the app counts. The
 * delete toast had the gap from the other side: «اتحذفت 3 صور، وتعذر حذف 2» never said the unit at
 * all for the second number.
 *
 * Arabic counts a dual and changes its plural at eleven: «صورة واحدة», «صورتين», «3 صور» up to ten,
 * and «11 صورة» from eleven up.
 */
object Pictures {

    fun of(n: Int): String = when {
        n == 1 -> "صورة واحدة"
        n == 2 -> "صورتين"
        n in 3..10 -> "$n صور"
        else -> "$n صورة"
    }
}
