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

        /**
         * The presses arrived and the recorder took none of them.
         *
         * The recorder arms a moment after the session is aimed, so a teach whose first presses land
         * before that used to be told the phone was not delivering - he went and checked accessibility
         * over a phone that was working. Said as what it is: the touches came and the app missed them.
         */
        TOUCHES_LOST,

        /** Taps arrived and the screen changed, but no picture was cut from the frames: nothing to save. */
        NO_PICTURES,
        GAME_NOT_IN_FRONT,
        STOPPED_EARLY,
        ALREADY_RECORDING,

        /** A run is live: the projection is already reading the screen, so a teach would be a second one. */
        RUN_LIVE,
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
        Cause.TOUCHES_LOST -> com.fishbot.R.string.cause_touches_lost
        Cause.NO_CHANGE -> com.fishbot.R.string.cause_no_change
        Cause.NO_PICTURES -> com.fishbot.R.string.cause_no_pictures
        Cause.GAME_NOT_IN_FRONT -> com.fishbot.R.string.cause_game_not_front
        Cause.STOPPED_EARLY -> com.fishbot.R.string.cause_stopped_early
        Cause.ALREADY_RECORDING -> com.fishbot.R.string.cause_already_recording
        Cause.RUN_LIVE -> com.fishbot.R.string.cause_run_live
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
        /**
         * Presses the phone delivered while the session was aimed - the phone's own count.
         *
         * Separate from [touches], which is what the recorder took. They were one number until now:
         * the diagnosis read the recorder's count and answered «مفيش لمسات بتوصل من اللعبة» about a
         * phone that had delivered every press, because the recorder arms a moment after the session
         * and his first presses land before it. Defaults to [touches] so a caller that knows one number
         * keeps the reading it had.
         */
        seen: Int = touches,
        frames: Int,
        diffs: Int,
        steps: Int = -1,
        /**
         * True when this session had no pictures at all, because the projection was never granted.
         *
         * The session then ends with whatever the counters say, and «اللعبة مش قدام» was one of them - a
         * sentence about the game, over a recording that could never have worked. He acted on it and went
         * back to chasing the game package, which is what tonight was made of.
         */
        noImages: Boolean = false
    ): Cause = when {
        !serviceOn -> Cause.SERVICE_OFF
        // Frames first: a session with frames has no refused capture, whatever the flag said at start. The flag is an
        // intent - a start that went through the no-images branch - and the count is the fact. On Android 11+ that
        // session still gets frames, because the shot path is gated by the recorder and the SDK, not by requireFrames;
        // so a session with forty frames and six presses that saved nothing reported «الالتقاط اترفض», and he went
        // back to chasing the game package for a capture that had worked.
        frames == 0 && noImages -> Cause.CAPTURE_REFUSED
        frames == 0 -> Cause.NO_FRAMES
        // The phone's count decides whether the presses arrived. The recorder's decides whether it took
        // them, and that is a different fault with a different sentence: nothing to fix on the phone,
        // something to fix in the app.
        seen == 0 -> Cause.NO_TOUCHES
        touches == 0 -> Cause.TOUCHES_LOST
        !gameInFront -> Cause.GAME_NOT_IN_FRONT
        diffs == 0 -> Cause.NO_CHANGE
        // The taps were accepted and the screen did change - there was simply no frame in hand to cut
        // a picture from, so there was nothing to save. This was reported as a write failure, which
        // sent him to his storage for something the capture never delivered.
        steps == 0 -> Cause.NO_PICTURES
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
