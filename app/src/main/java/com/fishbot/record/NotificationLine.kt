package com.fishbot.record

/**
 * What the run's own notification says, from the three lines the app keeps about a run.
 *
 * The notification is the only thing he sees while the game is in front and the bubble is off, so its text is the
 * answer to "what is it doing, and is it stuck". It used to be read from [ModeRun]'s status alone, and only the
 * mode path writes that: during an autopilot run the shade sat on «بيلتقط الشاشة» whatever the bot was doing, and
 * a run of one event never posted its ending at all because the post sat behind a summary that is empty for one
 * event. The three sources, in the order they are trusted:
 *
 * - [mode] is the run's own sentence, and it is the newest on every path that ends a run - the mode doors and the
 *   autopilot's own two endings all write it before posting.
 * - [flow] is the live line the autopilot path writes every frame. It outranks the stop line because during a run
 *   it is the only one that is current, and a stale stop line from an earlier run in the same service would
 *   otherwise sit in the shade over a run that is pressing.
 * - [stop] is the line a run stopped with, kept for the case where a door closed the run without a sentence.
 *
 * Pure and here, because "which line wins" is a decision no failure points at: every rung is a valid sentence, so
 * the wrong one reads as a run doing something it is not.
 */
object NotificationLine {

    /** The last rung, when nothing has been said yet: the run is on and has not described itself. */
    const val GENERIC = "بيلتقط الشاشة"

    /**
     * He paused the capture himself: no frame is processed until he resumes it.
     *
     * The state outranks the three lines, and that is the one thing that is not like the others. The
     * shade is what he reads while the game is in front with the bubble switched off - the app says so
     * itself - and through a pause it went on saying «بيلتقط الشاشة», because none of the three lines
     * is about the pause and nothing posted on it. So the one surface he was looking at claimed a
     * capture that was taking no pictures, and the bubble, which says «موقوف مؤقتًا», was the only
     * thing that disagreed.
     */
    const val PAUSED = "موقوف مؤقتًا — مفيش صور"

    /**
     * [recording] is the teach's own line, from LiveStatus: what is being recorded and whether his taps arrive.
     *
     * It outranks the three lines for the same reason the pause does - none of the three is about a teach, so during
     * one the shade carried the last run's sentence - and it sits under the pause, because a paused teach is not
     * recording either.
     */
    fun of(
        mode: String,
        flow: String,
        stop: String,
        paused: Boolean = false,
        recording: String = ""
    ): String {
        if (paused) return PAUSED
        if (recording.isNotBlank()) return recording
        return mode.ifBlank { flow }.ifBlank { stop }.ifBlank { GENERIC }
    }
}
