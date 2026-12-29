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
    fun aSecondPressWhileRecordingIsTheStopWord() {
        assertEquals(
            Verdict.RUNNING,
            TeachStartVerdict.of(wasRunning = true, active = true, awaitingConsent = false, serviceUp = true)
        )
    }
}
