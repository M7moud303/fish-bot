package com.fishbot.ui

/**
 * Steps counted in Arabic, under the name every page already calls.
 *
 * The rule used to live here, and it was the only count in the app that had one: the events list and
 * the review line built their numbers by hand and said «2 حدث» and «3 محاولة». It is [Counts]' now,
 * for every noun the app counts, and this is the name the pages keep calling.
 */
object Steps {

    fun of(n: Int): String = Counts.steps(n)
}
