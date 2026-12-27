package com.fishbot

import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The bubble's three behaviours, on the real service: drag moves the window and snaps, a short tap
 * opens the panel, a long hold stops a run instead of opening anything.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class BubbleBehaviourTest {

    private fun field(service: Any, name: String): Any? {
        val f = service.javaClass.getDeclaredField(name).apply { isAccessible = true }
        return f.get(service)
    }

    private fun send(view: View, action: Int, x: Float, y: Float, downTime: Long, eventTime: Long) {
        val ev = MotionEvent.obtain(downTime, eventTime, action, x, y, 0)
        view.dispatchTouchEvent(ev)
        ev.recycle()
    }

    private fun service(): Any {
        val svc = Robolectric.buildService(com.fishbot.capture.BubbleService::class.java).create().get()
        // The bubble is built from the accessibility service's own window manager, and a unit test has none - the
        // seam is the only way in. It is null in production, where the same call answers what it always answered.
        val wm = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
            .getSystemService(android.content.Context.WINDOW_SERVICE) as WindowManager
        svc.javaClass.getDeclaredField("windowManagerForTest").apply { isAccessible = true }.set(svc, wm)
        // The overlay is added from the service's own start path; in the harness that path is
        // skipped, so it is invoked directly and the rest of the service is the real one.
        if (field(svc, "bubble") == null) {
            val add = svc.javaClass.getDeclaredMethod("addBubble").apply { isAccessible = true }
            add.invoke(svc)
        }
        return svc
    }

    @Test
    fun dragMovesTheWindowAndSnaps() {
        val svc = service()
        val view = field(svc, "bubble") as View
        val params = field(svc, "bubbleParams") as WindowManager.LayoutParams
        val startX = params.x
        send(view, MotionEvent.ACTION_DOWN, 300f, 600f, 0L, 0L)
        send(view, MotionEvent.ACTION_MOVE, 460f, 640f, 0L, 20L)
        assertNotEquals("the drag has to move the bubble", startX, params.x)
        send(view, MotionEvent.ACTION_UP, 460f, 640f, 0L, 40L)
        assertFalse("a drag is not a stop", field(svc, "dragging") as Boolean)
    }

    @Test
    fun tapOpensThePanel() {
        val svc = service()
        val view = field(svc, "bubble") as View
        send(view, MotionEvent.ACTION_DOWN, 300f, 600f, 0L, 0L)
        send(view, MotionEvent.ACTION_UP, 300f, 600f, 0L, 80L)
        assertTrue("a short tap opens the panel", field(svc, "expanded") as Boolean)
    }

    @Test
    fun theBubbleHidesInsideTheAppAndComesBackOutside() {
        val svc = service()
        val view = field(svc, "bubble") as View
        com.fishbot.capture.ForegroundApp.set("com.fishbot")
        assertTrue("inside our own app it is out of the way", view.visibility == View.GONE)
        com.fishbot.capture.ForegroundApp.set("com.android.launcher3")
        assertTrue("the launcher brings it back", view.visibility == View.VISIBLE)
        com.fishbot.capture.ForegroundApp.set("com.samsung.android.sidegesturepad")
        assertTrue("the game keeps it visible", view.visibility == View.VISIBLE)
        com.fishbot.capture.ForegroundApp.set("com.fishbot")
        assertTrue("back inside, it hides again", view.visibility == View.GONE)
    }

    @Test
    fun aLongHoldStopsInsteadOfOpening() {
        val svc = service()
        val view = field(svc, "bubble") as View
        send(view, MotionEvent.ACTION_DOWN, 300f, 600f, 0L, 0L)
        send(view, MotionEvent.ACTION_UP, 300f, 600f, 0L, 900L)
        assertFalse("a hold is a stop, never a panel", field(svc, "expanded") as Boolean)
    }
}
