package com.fishbot

import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A page standing on home closes when it is dragged sideways. The gesture is the door's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DoorSwipeTest {

    private fun event(action: Int, x: Float, y: Float): MotionEvent =
        MotionEvent.obtain(0L, 0L, action, x, y, 0)

    @Test
    fun aDragAwayFromHomeClosesThePage() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        var closed = false
        val door = com.fishbot.ui.DoorFrame(context) { closed = true }
        // A page with a clickable row on it, the way every page over home is built.
        val page = FrameLayout(context).apply {
            addView(View(context).apply {
                isClickable = true
                layoutParams = FrameLayout.LayoutParams(1000, 1000)
            })
        }
        door.addView(page, FrameLayout.LayoutParams(1000, 1600))
        door.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        door.layout(0, 0, 1000, 1600)

        door.dispatchTouchEvent(event(MotionEvent.ACTION_DOWN, 700f, 800f))
        var x = 700f
        while (x > 150f) {
            x -= 40f
            door.dispatchTouchEvent(event(MotionEvent.ACTION_MOVE, x, 800f))
        }
        door.dispatchTouchEvent(event(MotionEvent.ACTION_UP, x, 800f))
        // The close is the end of a 160ms animation: in this harness the looper has to be driven or
        // the end action never runs and the test would be measuring the clock, not the gesture.
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        org.robolectric.shadows.ShadowLooper.getShadowMainLooper().idleFor(java.time.Duration.ofMillis(400))

        assertTrue(
            "a sideways drag across the page did not close it - the gesture never reached the door",
            closed
        )
    }
}
