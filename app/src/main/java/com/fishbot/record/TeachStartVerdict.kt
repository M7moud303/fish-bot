package com.fishbot.record

/**
 * Why a press on a teach button did or did not start a session, from the four facts that decide it.
 *
 * The page used to infer this from one boolean: it called the start, then read
 * `EventRecorder.active`, and a false answer meant "the accessibility service is closed". That is one of
 * three reasons. A start with no capture running says its consent instruction, arms the request, bounces
 * home with EXTRA_START_CAPTURE and returns with the recorder still inactive - so the page told him the
 * service was off and opened the accessibility settings screen over a consent dialog that was on its way,
 * and neither half was true. It is reachable on every second teach, because each teach ends by stopping
 * the capture and capture stays off until the badge starts it.
 *
 * Pure, so the four cases are pinned without a page, a service or a dialog.
 */
object TeachStartVerdict {

    enum class Verdict {
        /** A session is already recording: nothing to start, and the stop word is the way out. */
        RUNNING,

        /** The consent request is in flight: the bounce carries it, and nothing else may open. */
        WAITING_FOR_CONSENT,

        /** The accessibility service is closed: the settings screen is the answer. */
        NO_SERVICE,

        /**
         * The service is up and the recorder still refused the start - on his phone, a teach that
         * needs frames on Android 8, 9 or 10, where this service cannot take a screenshot.
         *
         * Its own verdict because the accessibility sentence would be false here, and so would
         * "recording": both send him to fix something that is not the problem.
         */
        REFUSED,

        /**
         * A run is live, so nothing was started - and the remedy is not on the phone.
         *
         * Its own verdict because the other four all send him to fix something, and this one sends him to
         * stop a run: the projection is already reading the screen, so a teach on top of it starts nothing,
         * and the run pauses when the game leaves the front and stops three minutes later.
         */
        RUN_LIVE,

        /** The start took. */
        STARTED
    }

    fun of(
        wasRunning: Boolean,
        active: Boolean,
        awaitingConsent: Boolean,
        serviceUp: Boolean,
        startRefused: Boolean = false,
        /**
         * A run was live when the start was asked for. Read before [startRefused]: a live run is the more
         * specific answer, and its remedy is different - stop the run, not fix the phone.
         */
        runLive: Boolean = false
    ): Verdict = when {
        wasRunning -> Verdict.RUNNING
        runLive -> Verdict.RUN_LIVE
        active -> Verdict.STARTED
        // Checked before the service, because a consent that is on its way looks exactly like a refusal
        // to a reader that only has the two booleans - and the service can be perfectly fine here.
        awaitingConsent -> Verdict.WAITING_FOR_CONSENT
        // A closed service is the first explanation for an inactive recorder, and it is the only one
        // with a screen to open.
        !serviceUp -> Verdict.NO_SERVICE
        // The service is up and the recorder refused anyway. The old fall-through called this STARTED,
        // so the page said "recording" about a session that recorded nothing.
        startRefused -> Verdict.REFUSED
        else -> Verdict.STARTED
    }
}
