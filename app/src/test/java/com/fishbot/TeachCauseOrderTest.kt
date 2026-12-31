package com.fishbot

import com.fishbot.record.TeachDiag
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The cause of a teach that saved no steps, from what the session counted.
 *
 * The no-images flag is the start's intent, not what the frames did: a session that began through the no-images
 * branch still gets frames on Android 11+, and answering «الالتقاط اترفض» for it sent him to chase the game package
 * for a capture that had worked.
 */
class TeachCauseOrderTest {

    @Test
    fun aSessionWithFramesNeverReportsARefusedCapture() {
        // Forty frames, six presses taken, the screen never changed: the cause is the screen, not the capture.
        assertEquals(
            TeachDiag.Cause.NO_CHANGE,
            TeachDiag.diagnose(
                serviceOn = true, gameInFront = true, touches = 6, seen = 6,
                frames = 40, diffs = 0, steps = 0, noImages = true
            )
        )
    }

    @Test
    fun aSessionWithNoFramesStillSaysTheCaptureWasRefused() {
        // The falsifier: the ordering must not go so far that a capture which really delivered nothing is called
        // something else.
        assertEquals(
            TeachDiag.Cause.CAPTURE_REFUSED,
            TeachDiag.diagnose(
                serviceOn = true, gameInFront = true, touches = 0, seen = 0,
                frames = 0, diffs = 0, steps = 0, noImages = true
            )
        )
        assertEquals(
            TeachDiag.Cause.NO_FRAMES,
            TeachDiag.diagnose(
                serviceOn = true, gameInFront = true, touches = 0, seen = 0,
                frames = 0, diffs = 0, steps = 0, noImages = false
            )
        )
    }
}
