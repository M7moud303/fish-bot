package com.fishbot

import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The keep-screen-on step can never be the reason the app goes down.
 *
 * applyState runs while the bubble is being created - before the window is attached - and it now
 * asks for FLAG_KEEP_SCREEN_ON. An update on a view that is not attached, or a refused overlay
 * update, must be a no-op: this path exists to keep the screen awake during a run, not to end the
 * app at the moment he starts one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BubbleKeepOnTest {

    private fun field(svc: Any, name: String): Any? =
        svc.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(svc)

    private fun set(svc: Any, name: String, value: Any?) {
        svc.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(svc, value)
    }

    @Test
    fun applyingStateWithADetachedBubbleDoesNotTouchTheWindow() {
        val svc = Robolectric.buildService(com.fishbot.capture.BubbleService::class.java).create().get()
        val view = com.fishbot.capture.BubbleView(svc)
        val params = WindowManager.LayoutParams()
        val before = params.flags
        set(svc, "bubble", view)
        set(svc, "bubbleParams", params)

        // Nothing attached: the call must return without touching the window or throwing.
        val apply = svc.javaClass.getDeclaredMethod("applyKeepScreenOn").apply { isAccessible = true }
        apply.invoke(svc)

        assertEquals("an unattached bubble keeps the flags it had", before, params.flags)
        assertEquals("the bubble is still the one it was given", view, field(svc, "bubble"))
    }

    @Test
    fun applyingStateItselfIsSafeWithNoBubbleAtAll() {
        val svc = Robolectric.buildService(com.fishbot.capture.BubbleService::class.java).create().get()
        val applyState = svc.javaClass.getDeclaredMethod("applyState").apply { isAccessible = true }

        // No bubble, no params: the whole state pass must be a no-op rather than a crash.
        applyState.invoke(svc)

        assertEquals("nothing was created", null, field(svc, "bubble"))
    }
}
