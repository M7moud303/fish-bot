package com.fishbot

import com.fishbot.record.TeachStartVerdict
import com.fishbot.record.TeachStartVerdict.Verdict
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The four ways a teach press can end, and the one that used to be read as a closed service.
 *
 * The wiring is not covered here: that the page says the right sentence and opens nothing while a
 * consent is in flight needs the page.
 */
class TeachStartVerdictTest {

    @Test
    fun aConsentOnItsWayIsNotAClosedService() {
        // The service is up and the start armed a consent request: nothing is active yet, and the
        // accessibility screen is not the answer.
        assertEquals(
            Verdict.WAITING_FOR_CONSENT,
            TeachStartVerdict.of(wasRunning = false, active = false, awaitingConsent = true, serviceUp = true)
        )
    }

    @Test
    fun aClosedServiceIsTheSettingsScreen() {
        assertEquals(
            Verdict.NO_SERVICE,
            TeachStartVerdict.of(wasRunning = false, active = false, awaitingConsent = false, serviceUp = false)
        )
    }

    @Test
    fun aSessionThatStartedSaysSo() {
        assertEquals(
            Verdict.STARTED,
            TeachStartVerdict.of(wasRunning = false, active = true, awaitingConsent = false, serviceUp = true)
        )
    }

    @Test
    fun aLiveRunIsItsOwnAnswerAndNotASuccess() {
        // A run is playing: the recorder refuses (AutoRecord.startChecked, TapGate.runActive), no other
        // flag is set, and the service is up - so the five old facts all said nothing happened and the
        // verdict was STARTED, sending him to the game for a repair that could not start. The remedy is
        // the run, not the phone.
        assertEquals(
            Verdict.RUN_LIVE,
            TeachStartVerdict.of(
                wasRunning = false, active = false, awaitingConsent = false,
                serviceUp = true, runLive = true
            )
        )
        // And it is read before the refusal: a live run is the more specific answer.
        assertEquals(
            Verdict.RUN_LIVE,
            TeachStartVerdict.of(
                wasRunning = false, active = false, awaitingConsent = false,
                serviceUp = true, startRefused = true, runLive = true
            )
        )
    }

    @Test
    fun aRefusalWithTheServiceUpIsNotASuccess() {
        // The recorder refused with the service up - on his phone, a frames teach on Android 8-10.
        // The old fall-through answered STARTED here, so the page said it was recording.
        assertEquals(
            Verdict.REFUSED,
            TeachStartVerdict.of(
                wasRunning = false, active = false, awaitingConsent = false,
                serviceUp = true, startRefused = true
            )
        )
    }

    @Test
    fun aClosedServiceIsStillTheSettingsScreenEvenWhenTheStartRefused() {
        // Both are true when the service is gone: the refusal is a symptom, and the sentence that
        // names the missing service is the one with a screen behind it.
        assertEquals(
            Verdict.NO_SERVICE,
            TeachStartVerdict.of(
                wasRunning = false, active = false, awaitingConsent = false,
                serviceUp = false, startRefused = true
            )
        )
    }

    @Test
    fun aSecondPressWhileRecordingIsTheStopWord() {
        assertEquals(
            Verdict.RUNNING,
            TeachStartVerdict.of(wasRunning = true, active = true, awaitingConsent = false, serviceUp = true)
        )
    }
}
