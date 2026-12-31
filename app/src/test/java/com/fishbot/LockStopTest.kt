package com.fishbot

import com.fishbot.capture.CaptureService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A lock is not the projection being taken away, and the two must not read the same.
 *
 * The platform stops screen projection when the phone locks, and it arrives through the same callback as a stop he
 * caused or another app took. The public callback carries no reason code, so the keyguard is the only witness that
 * separates them: locked means the phone did what phones do and nothing is wrong with the run; anything else is
 * something he has to act on.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LockStopTest {

    @Test
    fun aStopWhileThePhoneIsLockedIsTheLock() {
        assertEquals(
            CaptureService.LOCK_LINE,
            CaptureService.projectionStopLine(keyguardLocked = true, sdk = 34)
        )
    }

    /**
     * Android 15 QPR1 and up: the lock ends the projection, so the sentence says the capture ended and asks for the
     * consent again. On 14 and below the session survived the lock and the run only paused, and there the old
     * sentence is still exactly true.
     */
    @Test
    fun aLockOnFifteenSaysTheCaptureEndedAndNeedsConsentAgain() {
        assertEquals(
            CaptureService.LOCK_ENDED_LINE,
            CaptureService.projectionStopLine(keyguardLocked = true, sdk = 35)
        )
        assertEquals(
            CaptureService.LOCK_ENDED_LINE,
            CaptureService.projectionStopLine(keyguardLocked = true, sdk = 36)
        )
        assertEquals(
            CaptureService.LOCK_LINE,
            CaptureService.projectionStopLine(keyguardLocked = true, sdk = 34)
        )
        // The version does not change what a projection taken away from him means.
        assertEquals(
            CaptureService.PROJECTION_GONE_LINE,
            CaptureService.projectionStopLine(keyguardLocked = false, sdk = 35)
        )
        assertNotEquals(
            "a pause and a session that ended must never read the same on 15",
            CaptureService.LOCK_LINE,
            CaptureService.LOCK_ENDED_LINE
        )
    }

    @Test
    fun aStopWithThePhoneUnlockedIsTheProjectionBeingGone() {
        assertEquals(
            CaptureService.PROJECTION_GONE_LINE,
            CaptureService.projectionStopLine(keyguardLocked = false, sdk = 34)
        )
        assertNotEquals(
            "the two sentences must never be the same one",
            CaptureService.LOCK_LINE,
            CaptureService.PROJECTION_GONE_LINE
        )
    }
}
