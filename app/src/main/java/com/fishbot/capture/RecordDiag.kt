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
     * Every touch the service received, whether or not a recording was live to use it.
     *
     * [touchStarts] counts only the ones a live recorder took, so a session where the recorder came up
     * after he started touching read exactly like a session where the phone never delivered a touch at
     * all - and those two have nothing in common. This is the one that says whether the events arrived.
     */
    @Volatile var touchesSeen = 0
    @Volatile var touchStarts = 0
    @Volatile var touchEnds = 0
    @Volatile var diffsAccepted = 0
    @Volatile var lastRefusal = ""
    @Volatile var frames = 0

    fun reset() {
        clicks = 0
        touchesSeen = 0
        touchStarts = 0
        touchEnds = 0
        diffsAccepted = 0
        lastRefusal = ""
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
    }
}
