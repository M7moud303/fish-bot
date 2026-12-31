package com.fishbot.ui

/**
 * A short record of what the page move actually did on the device, so a report about the gesture can
 * be evidence instead of a description. Forty lines, oldest dropped, written only on a swipe or a
 * page open - never per frame.
 */
object PageTrace {

    /**
     * How long the last build of each page took, in milliseconds, keyed by the page.
     *
     * One field held this before, written around home's build and around the tree's: so the number on
     * «ما يراه البوت» could be home's, which is why the line that showed it was taken off that page.
     * Keyed, a page's number is its own, and a page that has never been timed has none.
     */
    private val builds = HashMap<String, Long>()

    /** Times one page's build. The page is the level for the tree's own pages, and [HOME] for home. */
    fun built(page: String, ms: Long) {
        synchronized(builds) { builds[page] = ms }
    }

    /**
     * That build as the page says it, or empty before one has been timed.
     *
     * Read on the render after the one it measures - a page draws before it is timed - so the line is
     * «آخر بناء» and not «بناء الصفحة دي». Nothing is said at zero: a zero is a build that was never
     * measured, and a readout that cannot be anything else is worse than none.
     */
    fun buildLine(page: String): String {
        val ms = synchronized(builds) { builds[page] ?: 0L }
        return if (ms <= 0L) "" else "آخر بناء: $ms مللي ثانية"
    }

    /** Home, which has no level of its own: the key its own build is timed under. */
    const val HOME = "home"


    private const val LIMIT = 40
    private val lines = ArrayDeque<String>()

    fun add(line: String) {
        synchronized(lines) {
            lines.addLast(line)
            while (lines.size > LIMIT) lines.removeFirst()
        }
    }

    fun dump(): String = synchronized(lines) {
        if (lines.isEmpty()) "مفيش حركة اتسجلت لسه" else lines.joinToString("\n")
    }
}
