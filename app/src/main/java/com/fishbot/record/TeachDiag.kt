package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import android.widget.Toast

/**
 * Why a teach run produced nothing. Every way a session can end with zero steps has one sentence,
 * and the app says it at the moment it happens and keeps saying it until something succeeds.
 *
 * A failed teach must never end in silence: he pressed, he played, and he deserves the reason.
 */
object TeachDiag {

    enum class Cause {
        NONE,
        SERVICE_OFF,
        CAPTURE_REFUSED,
        NO_FRAMES,
        NO_TOUCHES,
        NO_CHANGE,
        GAME_NOT_IN_FRONT,
        STOPPED_EARLY,
        ALREADY_RECORDING,
        SAVE_FAILED,

        /** Something on the teach path threw. The record of it is in the app's own log. */
        FAILED
    }

    @Volatile
    var cause: Cause = Cause.NONE
        private set

    @Volatile
    var at: Long = 0L
        private set

    /** The one line the screen shows. Empty when the last run was fine. */
    @Volatile
    var line: String = ""
        private set

    fun sentence(context: android.content.Context, c: Cause): String = context.getString(
        when (c) {
        Cause.NONE -> com.fishbot.R.string.cause_none
        Cause.SERVICE_OFF -> com.fishbot.R.string.cause_service_off
        Cause.CAPTURE_REFUSED -> com.fishbot.R.string.cause_capture_refused
        Cause.NO_FRAMES -> com.fishbot.R.string.cause_no_frames
        Cause.NO_TOUCHES -> com.fishbot.R.string.cause_no_touches
        Cause.NO_CHANGE -> com.fishbot.R.string.cause_no_change
        Cause.GAME_NOT_IN_FRONT -> com.fishbot.R.string.cause_game_not_front
        Cause.STOPPED_EARLY -> com.fishbot.R.string.cause_stopped_early
        Cause.ALREADY_RECORDING -> com.fishbot.R.string.cause_already_recording
        Cause.FAILED -> com.fishbot.R.string.cause_failed
        Cause.SAVE_FAILED -> com.fishbot.R.string.cause_save_failed
        }
    )

    /**
     * Which cause a finished run with zero steps actually had, from what the run itself counted.
     * The order matters: a service that was off explains everything else.
     */
    fun diagnose(
        serviceOn: Boolean,
        gameInFront: Boolean,
        touches: Int,
        frames: Int,
        diffs: Int
    ): Cause = when {
        !serviceOn -> Cause.SERVICE_OFF
        frames == 0 -> Cause.NO_FRAMES
        touches == 0 -> Cause.NO_TOUCHES
        !gameInFront -> Cause.GAME_NOT_IN_FRONT
        diffs == 0 -> Cause.NO_CHANGE
        else -> Cause.NO_CHANGE
    }

    /** Says it once, out loud, and keeps it for the screens. */
    fun report(context: Context, c: Cause) {
        if (c == Cause.NONE) {
            clear()
            return
        }
        cause = c
        at = System.currentTimeMillis()
        line = sentence(context, c)
        SafetyLog.write(context, "teach: $c — $line")
        Toast.makeText(context, line, Toast.LENGTH_LONG).show()
    }

    fun clear() {
        cause = Cause.NONE
        at = 0L
        line = ""
    }
}
