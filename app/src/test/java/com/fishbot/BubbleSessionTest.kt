package com.fishbot

import android.app.Application
import android.content.Context
import android.provider.Settings
import com.fishbot.capture.BubbleControl
import com.fishbot.capture.BubbleService
import com.fishbot.capture.FishAccessibilityService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * A session starts with the control he needs over it.
 *
 * The bubble is the stop and pause control he uses over the game, and it is a service of its own.
 * Nothing started it when a capture session started - only the switch on the home page did - so the
 * one session that had a bubble was the one right after he flipped the switch. The capture service
 * stops the bubble when a session ends, so every session after that began with no control on the
 * screen at all. These cases pin the start to the session, and pin it to his own choice and both
 * gates: a bubble he turned off, or one the system would not let draw, is not started.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BubbleSessionTest {

    private fun context(): Context = org.robolectric.RuntimeEnvironment.getApplication()

    private fun prefs() = context().getSharedPreferences(BubbleService.PREFS, Context.MODE_PRIVATE)

    /** Both gates open, as they are on a phone where capture can start at all. */
    private fun gatesOpen() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        val flat = "${context().packageName}/${FishAccessibilityService::class.java.name}"
        Settings.Secure.putString(
            context().contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            flat
        )
    }

    private fun nextStartedService(): String? =
        Shadows.shadowOf(context() as Application).nextStartedService?.component?.className

    @Test
    fun aSessionStartsWithTheBubbleHeLeftOn() {
        gatesOpen()
        prefs().edit().putBoolean(BubbleService.KEY_BUBBLE_ON, true).apply()
        assertTrue("the session asks for the bubble", BubbleControl.startForSession(context()))
        assertEquals(
            "and what it asks for is the bubble service",
            BubbleService::class.java.name,
            nextStartedService()
        )
    }

    @Test
    fun aBubbleHeTurnedOffIsNotStarted() {
        gatesOpen()
        prefs().edit().putBoolean(BubbleService.KEY_BUBBLE_ON, false).apply()
        assertFalse("off is off", BubbleControl.startForSession(context()))
        assertNull("nothing is started", nextStartedService())
    }

    @Test
    fun theOverlayChoiceBeingOffStopsItToo() {
        gatesOpen()
        prefs().edit()
            .putBoolean(BubbleService.KEY_BUBBLE_ON, true)
            .putBoolean(BubbleService.KEY_OVERLAY_ON, false)
            .apply()
        assertFalse("he turned overlays off, so the bubble cannot appear", BubbleControl.startForSession(context()))
        assertNull("nothing is started", nextStartedService())
    }
}
