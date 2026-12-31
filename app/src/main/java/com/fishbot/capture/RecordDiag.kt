package com.fishbot.capture

import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

/**
 * Why a recording produced the steps it did, or none at all. Every signal that fires is counted,
 * and every refusal says why, so one line in safety.log answers "what did his game actually do".
 */
object RecordDiag {

    @Volatile var clicks = 0
    /**
     * Every touch the service was handed while a session was aimed or live, whether a recorder took it.
     *
     * [touchStarts] counts only the ones a live recorder took, so a session where the recorder came up
     * after he started touching read exactly like a session where the phone never delivered a touch at
     * all - and those two have nothing in common. This is the one that says whether the events arrived.
     *
     * One session's, and only while the game is in front: the service is handed touches from every app,
     * and his finger on the shade is not a press the teach lost.
     *
     * It is counted through [onTouch] and not by the service directly, because the count has to be a
     * session's and not the day's: the page shows it beside the ones a recorder took, and a number that
     * kept rising while he tapped around the app after the teach read as touches that teach had lost.
     */
    @Volatile var touchesSeen = 0
    @Volatile var touchStarts = 0
    @Volatile var touchEnds = 0
    @Volatile var diffsAccepted = 0
    @Volatile var lastRefusal = ""
    @Volatile var frames = 0

    /**
     * Every refusal of this session, by reason, in the order each first happened.
     *
     * [lastRefusal] answers the live line's question - what was refused last - and it cannot answer "what did this
     * session lose, and why". Six sites refuse for six different reasons (a press outside the game, on our panel or
     * bubble, the bot's own press during a run, no change on the screen, a diff that failed), so a session with four
     * refused presses for three reasons printed one of them and the counters said presses were lost without saying
     * why. Insertion order, because the first refusal of a session is usually the one that explains the rest.
     */
    private val refusals = LinkedHashMap<String, Int>()

    /**
     * Counts one refusal and remembers it as the last one - the one door the six sites use.
     *
     * A blank reason is not a refusal: a caller with nothing to say leaves both the count and the line alone.
     */
    fun refusal(reason: String) {
        if (reason.isBlank()) return
        lastRefusal = reason
        synchronized(refusals) { refusals[reason] = (refusals[reason] ?: 0) + 1 }
    }

    /** The session's refusals, counted and in the order they happened, or "" when nothing was refused. */
    fun refusalsLine(): String {
        val counted = synchronized(refusals) {
            refusals.entries.joinToString(" · ") { it.value.toString() + "×" + it.key }
        }
        return if (counted.isEmpty()) "" else "refusals: " + counted
    }

    /**
     * One touch the service was handed, and whether a session was aimed or live to use it.
     *
     * A touch outside a session is his finger on this app, not a touch the teach lost, and it is not
     * counted: the page reads this number against [touchStarts], and a count that ran all day made
     * every teach look like it dropped the presses he made afterwards. A session that is aimed but not
     * yet live still counts - the recorder arms after he has started pressing his way into the game,
     * which is the case this number exists for.
     */
    fun onTouch(aimedOrLive: Boolean) {
        if (aimedOrLive) touchesSeen++
    }

    fun reset() {
        clicks = 0
        touchesSeen = 0
        touchStarts = 0
        touchEnds = 0
        diffsAccepted = 0
        lastRefusal = ""
        synchronized(refusals) { refusals.clear() }
        frames = 0
    }

    fun summary(): String = buildString {
        append("signals: clicks=").append(clicks)
        append(" touchesSeen=").append(touchesSeen)
        append(" touchStarts=").append(touchStarts)
        append(" touchEnds=").append(touchEnds)
        append(" frames=").append(frames)
        append(" diffs=").append(diffsAccepted)
        if (lastRefusal.isNotEmpty()) append(" last refusal: ").append(lastRefusal)
        // Every reason, not only the last one: the counters above say presses were lost, and this says why.
        refusalsLine().takeIf { it.isNotEmpty() }?.let { append(" ").append(it) }
    }
}
