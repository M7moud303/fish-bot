package com.fishbot.record

/**
 * What a lost accessibility service has to end, decided from three facts and nothing else.
 *
 * Every press and every read of the screen goes through that service, so with it gone a live run
 * presses nothing and its step times out - the record blames a taught row for a service that was
 * switched off. A live teach is the same loss with no step to blame: it sits saying "recording"
 * while nothing is recorded. A capture with neither is left alone on purpose, because a service he
 * switched off and on within a few seconds must not cost him the projection consent again.
 *
 * Pure, so the decision can be tested without a phone or a service: the service keeps the objects,
 * this keeps the answer.
 */
object AccessibilityLost {

    enum class Action {
        /** Nothing is live: leave the capture alone. */
        NOTHING,

        /** A teach with no run behind it: drop its frames and its aim, keep capturing. */
        CANCEL_TEACH,

        /** A run: end it with the line that says the service went. */
        END_RUN,

        /** Both: the teach is dropped and the run ends. */
        CANCEL_TEACH_AND_END_RUN
    }

    /**
     * What a lost service has to end when there is no capture service at all.
     *
     * The capture service is the only place a run lives, so with none there is nothing but a teach -
     * and a teach is not the capture. It records from the accessibility service's own screenshots,
     * which is what makes a session with no images possible in the first place: the capture that never
     * came up, or the consent that was never asked, still leaves him a session. With the accessibility
     * service gone, that session has no taps and no frames, and nothing else ends it - its own ceiling
     * is checked in EventRecorder.onFrame, and the frames came from the service that just died. It is
     * cancelled here for the same reason [decide] cancels one that has a capture behind it.
     */
    fun decideWithoutCapture(teachLive: Boolean): Action =
        if (teachLive) Action.CANCEL_TEACH else Action.NOTHING

    /**
     * What a lost service has to end, from the three facts.
     *
     * The teach is asked about first, whatever the capture is doing. It is not the capture: it records from the
     * accessibility service's own screenshots, which is what makes a session with no pictures possible at all - so a
     * teach can be live with no capture service running, and asked after the capture test it was left live with no
     * service object at all. That session said it was recording with no taps and no frames behind it, and every
     * later teach was refused ALREADY_RECORDING with nothing on screen saying why: the ghost session
     * [decideWithoutCapture] exists to close, in the one case where there is no service object to ask.
     *
     * The capture is still left alone when nothing is live, because a service he switched off and on must not cost
     * him the projection consent again.
     */
    fun decide(captureRunning: Boolean, teachLive: Boolean, runLive: Boolean): Action = when {
        teachLive && runLive -> Action.CANCEL_TEACH_AND_END_RUN
        teachLive -> Action.CANCEL_TEACH
        !captureRunning -> Action.NOTHING
        runLive -> Action.END_RUN
        else -> Action.NOTHING
    }
}
