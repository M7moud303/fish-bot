package com.fishbot.record

/**
 * The first-try count, or the honest word for not having measured it.
 *
 * A run that never got that far has none, and a zero there would read as "every step needed a second
 * go" - a claim about steps the run never attempted. Two surfaces show this number: the row card and
 * the event page print it through RowVerdict, and the report that leaves the phone used to print the
 * bare zero, so the same run read as «مش مقيس» on the card and as 0 in the file.
 *
 * It lives here, with no Android in it, so the rule has one implementation and that implementation can
 * be run on its own.
 */
object FirstTry {

    /**
     * «مش مقيس» for a run that scored nothing at all, the number itself otherwise.
     *
     * The question is not whether the count is zero, it is whether the run scored any step: a run that
     * recorded three steps and none of them first time measured a real zero, and printing «مش مقيس» over
     * it read as a run that died on its first step. [done] is how many steps the run recorded, and every
     * caller already holds it.
     */
    fun of(first: Int, done: Int): String =
        if (done <= 0) "مش مقيس" else first.coerceAtLeast(0).toString()
}
