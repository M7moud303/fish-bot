package com.fishbot.ui

/**
 * The app's counts, said the way Arabic counts them, in one place.
 *
 * Arabic counts a dual and changes its plural at eleven: one is a phrase («خطوة واحدة»), two is the
 * dual («خطوتين»), three to ten take the plural with the number («3 خطوات»), and eleven and up go back
 * to the singular («11 خطوة»).
 *
 * Steps had this rule to themselves, and the other counts were written without it: the events list
 * said «2 حدث» and the review line said «3 محاولة», which is how neither is counted. One
 * implementation now, so a count added later has one place to come to.
 */
object Counts {

    fun steps(n: Int): String = of(n, "خطوة واحدة", "خطوتين", "خطوات", "خطوة")

    fun events(n: Int): String = of(n, "حدث واحد", "حدثين", "أحداث", "حدث")

    fun attempts(n: Int): String = of(n, "محاولة واحدة", "محاولتين", "محاولات", "محاولة")

    private fun of(n: Int, one: String, dual: String, few: String, many: String): String = when {
        n == 1 -> one
        n == 2 -> dual
        n in 3..10 -> "$n $few"
        else -> "$n $many"
    }
}
