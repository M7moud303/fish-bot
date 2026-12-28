package com.fishbot

import com.fishbot.capture.CaptureService
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * One app mirrored is not the display, and the platform is the only one that can say which.
 *
 * The virtual display is created at half the display size, so every frame is that size whatever is behind it: the
 * frame's own dimensions cannot tell a whole-screen capture from a single-app one. Android 14 reports the size of the
 * content it is mirroring, and that report is what these cases judge - a content size that is not the display means
 * the status and navigation bars are missing, and every taught crop is off by their height.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaptureScopeTest {

    private companion object {
        const val W = 1080
        const val H = 2340
        /** A status bar plus a navigation bar, which is what a mirrored app window is missing. */
        const val SHORTER = 2160
    }

    @Test
    fun theDisplayItselfIsTheDisplay() {
        assertTrue(CaptureService.contentIsTheDisplay(W, H, W, H))
        assertTrue(
            "a few pixels of rounding are not a different scope",
            CaptureService.contentIsTheDisplay(W - 4, H + 3, W, H)
        )
    }

    @Test
    fun aRotatedDisplayIsStillTheDisplay() {
        assertTrue(
            "a landscape game mirrors the same display with the sides swapped",
            CaptureService.contentIsTheDisplay(H, W, W, H)
        )
    }

    @Test
    fun anAppWindowIsNotTheDisplay() {
        assertFalse(
            "the bars are gone, so the origin and the height are both wrong",
            CaptureService.contentIsTheDisplay(W, SHORTER, W, H)
        )
    }

    @Test
    fun nothingReportedIsNotAVerdict() {
        assertTrue(
            "a check that cannot see must never stop a session that is working",
            CaptureService.contentIsTheDisplay(0, 0, W, H)
        )
        assertTrue(CaptureService.contentIsTheDisplay(W, H, 0, 0))
    }
}
