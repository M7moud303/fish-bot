package com.fishbot.ui

/**
 * A short record of what the page move actually did on the device, so a report about the gesture can
 * be evidence instead of a description. Forty lines, oldest dropped, written only on a swipe or a
 * page open - never per frame.
 */
object PageTrace {

    /** How long the last page took to build before its first frame, in milliseconds. */
    @Volatile
    var lastBuildMs: Long = 0L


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
