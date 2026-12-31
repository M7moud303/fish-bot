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

    /**
     * Screens the capture took, which is what the capture line counts.
     *
     * It was said with [steps], so a session that had taken 838 screens said «وصل 838 خطوة» while the
     * card above it counted one taught step and called that «خطوات» too. Two quantities, one word,
     * and he was right to read them as the same number disagreeing with itself.
     */
    fun shots(n: Int): String = of(n, "لقطة واحدة", "لقطتين", "لقطات", "لقطة")

    fun events(n: Int): String = of(n, "حدث واحد", "حدثين", "أحداث", "حدث")

    /**
     * The runs a day is credited for, which is not the same count as [events].
     *
     * PlayBudget credits a run that played; the ledger's own event line counts every event=done line, and a failed
     * event writes one and earns nothing. The report he sends calls the first «credited» and the second «event runs»,
     * and the row on home said «أحداث» for the credited one - the same word the file uses for the other quantity, so
     * the number he had already seen arrived under a different name. One word for the credited count, in both.
     */
    fun credited(n: Int): String = of(n, "واحدة محسوبة", "اتنين محسوبين", "محسوبة", "محسوبة")

    fun attempts(n: Int): String = of(n, "محاولة واحدة", "محاولتين", "محاولات", "محاولة")

    fun rows(n: Int): String = of(n, "صف واحد", "صفين", "صفوف", "صف")

    fun times(n: Int): String = of(n, "مرة واحدة", "مرتين", "مرات", "مرة")

    fun seconds(n: Int): String = of(n, "ثانية واحدة", "ثانيتين", "ثواني", "ثانية")

    /**
     * Minutes, which [com.fishbot.record.PlayBudget] is the only counter of.
     *
     * The day's play time was measured and had no line of its own to be said in, so the first place
     * that shows it would have written the Arabic rule a fourth time.
     */
    fun minutes(n: Int): String = of(n, "دقيقة واحدة", "دقيقتين", "دقائق", "دقيقة")

    /** Hours, for the same reason: a screen read two hours ago is «ساعتين», not «2 ساعة». */
    fun hours(n: Int): String = of(n, "ساعة واحدة", "ساعتين", "ساعات", "ساعة")

    /** Pictures in a backup: «صورتين», not «2 صورة». */
    fun images(n: Int): String = of(n, "صورة واحدة", "صورتين", "صور", "صورة")

    /**
     * Pictures, which had their own file for one release. The rule was written twice - once here for
     * steps, once in Pictures.kt for pictures - and two homes for one rule is how they drift: the next
     * count gets written against whichever file its author found first. Pictures.of is this call now,
     * and Pictures.kt is gone.
     */
    fun pictures(n: Int): String = of(n, "صورة واحدة", "صورتين", "صور", "صورة")

    private fun of(n: Int, one: String, dual: String, few: String, many: String): String = when {
        n == 1 -> one
        n == 2 -> dual
        n in 3..10 -> "$n $few"
        else -> "$n $many"
    }
}
