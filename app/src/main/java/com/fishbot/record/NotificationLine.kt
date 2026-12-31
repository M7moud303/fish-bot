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

    fun of(mode: String, flow: String, stop: String): String =
        mode.ifBlank { flow }.ifBlank { stop }.ifBlank { GENERIC }
}
