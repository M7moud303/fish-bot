package com.fishbot.ui

/**
 * Steps counted in Arabic, said properly, in one place.
 *
 * The rule was already written twice - BrowsePage and HomeActivity each carried a copy - while four
 * other sentences built their count by hand and got it wrong: «2 خطوة» where the dual is «خطوتين»,
 * and «1 خطوات» on the page a one-step event opens.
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
