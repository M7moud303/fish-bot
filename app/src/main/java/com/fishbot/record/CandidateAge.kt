package com.fishbot.record

/**
 * How long a failed-frame candidate is worth offering.
 *
 * A candidate is a crop cut from the frame a step failed on. It is only meaningful while the screen it
 * was cut from is still the screen the game draws: a row that failed once and then stopped failing keeps
 * its candidate for ever otherwise, and three months later the card offers him a picture of a screen that
 * no longer exists. He accepts it - the app offered it - and the step's picture becomes a picture of a
 * gone screen, so the row then fails for a reason the app itself created.
 *
 * Pure and here, rather than inline in the file that stores the candidates, so the rule can be run on its
 * own: the storage needs a Context, a Bitmap and the row's file, and a rule that decides what to offer
 * him must not be reachable only from code no test can stand up.
 */
object CandidateAge {

    /** How long a candidate may wait for him before it is worth nothing. */
    const val KEEP_DAYS = 7L

    private const val DAY_MS = 24L * 60L * 60L * 1000L

    /**
     * Whether a candidate written at [at] may still be offered at [now].
     *
     * A candidate with no `at` - one this build did not write, or one whose time was lost - is not one
     * to offer either: there is no way to tell whether it is a day old or a year, and offering a picture
     * of a screen nobody can date is how a row ends up failing on a picture the app chose.
     */
    fun keep(at: Long, now: Long): Boolean = at > 0L && now - at <= KEEP_DAYS * DAY_MS
}
