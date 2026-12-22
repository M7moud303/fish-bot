package com.fishbot.capture

import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

/**
 * What a touch on the bubble means. Kept out of the service so the stop target can be checked
 * without a phone: a short touch opens or closes the panel, a drag moves the bubble, and a long
 * hold is a stop for whatever run is live.
 */
object BubbleGestures {

    /** How long he has to hold before it counts as "stop", in milliseconds. */
    const val STOP_HOLD_MS = 650L

    fun isStopHold(downAt: Long, upAt: Long, dragging: Boolean): Boolean =
        !dragging && upAt - downAt >= STOP_HOLD_MS
}
