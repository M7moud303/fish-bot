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

    fun decide(captureRunning: Boolean, teachLive: Boolean, runLive: Boolean): Action = when {
        !captureRunning -> Action.NOTHING
        teachLive && runLive -> Action.CANCEL_TEACH_AND_END_RUN
        teachLive -> Action.CANCEL_TEACH
        runLive -> Action.END_RUN
        else -> Action.NOTHING
    }
}
