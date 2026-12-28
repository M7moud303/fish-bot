package com.fishbot.ui

/**
 * How many steps a card may claim, when some of them cannot be seen.
 *
 * The status card prints one big number per side, and it printed the count of steps stored. A step
 * saved without a picture - a teach that ran while the capture was off, or a session that kept its
 * taps and no frames - is a step the bot cannot find on screen, so a card reading «5» over «خطوات
 * المسار» claimed five working steps when none of them would ever be pressed. That is the one thing
 * that card must not do: it is where he decides whether the row is ready.
 *
 * A number that is the whole truth stays a number. When it is not, the card says both halves rather
 * than choosing one, because the total is what he taught and the first number is what the bot has.
 */
object StepCount {

    /** «5» when every step carries a picture, «2 من 5» when only some do. */
    fun of(total: Int, seen: Int): String {
        val t = total.coerceAtLeast(0)
        val s = seen.coerceIn(0, t)
        return if (s == t) "$t" else "$s من $t"
    }
}
