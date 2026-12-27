package com.fishbot

import android.view.WindowManager
import com.fishbot.capture.OverlayWindows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Every window this app draws is a trusted accessibility overlay.
 *
 * Android treats an accessibility overlay as trusted and an application overlay as not, and while an
 * untrusted overlay is up every touch the game receives carries FLAG_WINDOW_IS_PARTIALLY_OBSCURED -
 * and a touch inside its square carries FLAG_WINDOW_IS_OBSCURED. The bubble is up for the whole of
 * every run, so the game saw an obscured screen for the whole of every run. This test is the thing
 * that stops somebody switching one of them back quietly.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OverlayTypeTest {

    @Test
    fun everyWindowIsATrustedAccessibilityOverlay() {
        assertEquals(
            "the bubble",
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            OverlayWindows.bubble(56, 0, 0).type
        )
        assertEquals(
            "the panel",
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            OverlayWindows.panel(212, 400, 0, 0).type
        )
        assertEquals(
            "the dim",
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            OverlayWindows.scrim().type
        )
        assertEquals(
            "the recording markers, which were already built this way",
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            OverlayWindows.marker().type
        )
    }

    @Test
    fun theMarkerStillTakesNoTouchAndTheBubbleStillDoes() {
        assertTrue(
            "the markers paint and never take a touch",
            (OverlayWindows.marker().flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0
        )
        assertEquals(
            "the bubble is his control, so it does take one",
            0,
            OverlayWindows.bubble(56, 0, 0).flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        )
    }
}
