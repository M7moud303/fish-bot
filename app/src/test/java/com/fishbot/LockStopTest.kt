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
        assertEquals(CaptureService.LOCK_LINE, CaptureService.projectionStopLine(keyguardLocked = true))
    }

    @Test
    fun aStopWithThePhoneUnlockedIsTheProjectionBeingGone() {
        assertEquals(CaptureService.PROJECTION_GONE_LINE, CaptureService.projectionStopLine(keyguardLocked = false))
        assertNotEquals(
            "the two sentences must never be the same one",
            CaptureService.LOCK_LINE,
            CaptureService.PROJECTION_GONE_LINE
        )
    }
}
