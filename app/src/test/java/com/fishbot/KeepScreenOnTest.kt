package com.fishbot

import android.view.WindowManager
import com.fishbot.capture.keepScreenOnFlags
import com.fishbot.capture.keepsScreenOn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The screen stays awake exactly while there is a run to protect.
 *
 * On Android 15 the screen sleeping ends the projection, and a stopped projection takes the run with
 * it: he starts a run, puts the phone down, and the bot stops pressing when the screen dims. The flag
 * lives on the bubble's own window, so it is held while a run is live and our app is not in front -
 * and released the moment he comes back to us, or when the run ends.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KeepScreenOnTest {

    @Test
    fun theScreenIsHeldOnlyWhileARunIsLiveAndTheGameIsInFront() {
        assertTrue("a run with the game in front", keepsScreenOn(running = true, oursInFront = false))
        assertFalse("our own page in front", keepsScreenOn(running = true, oursInFront = true))
        assertFalse("nothing running", keepsScreenOn(running = false, oursInFront = false))
    }

    @Test
    fun theFlagIsSetAndClearedWithoutTouchingTheRest() {
        val other = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

        val on = keepScreenOnFlags(other, want = true)
        assertTrue("the flag is on", (on and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0)
        assertEquals("and the window keeps its other flags", other, on and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv())

        val off = keepScreenOnFlags(on, want = false)
        assertEquals("clearing it leaves the window as it was", other, off)
    }
}
