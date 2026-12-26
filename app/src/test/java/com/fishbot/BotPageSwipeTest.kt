package com.fishbot

import android.view.MotionEvent
import android.view.View
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The bot page closes on a swipe back to home, the way every sub-page must.
 *
 * He reported «قائمة اللي البوت شايفه مش بتطلع بالسحب» on 261: the door's gesture works in
 * isolation (DoorSwipeTest), so this one dispatches through the activity the way his finger does,
 * with the page built by the app's own door.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class BotPageSwipeTest {

    private fun event(action: Int, x: Float, y: Float): MotionEvent =
        MotionEvent.obtain(0L, 0L, action, x, y, 0)

    @Test
    fun aSwipeClosesTheBotPage() {
        com.fishbot.ui.PageTransition.enabled = false
        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().resume().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)

        activity.showBotView()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)

        val door = root.findViewWithTag<View>("bot-view-page")
        assertNotNull("the bot page did not open at all", door)

        door!!.dispatchTouchEvent(event(MotionEvent.ACTION_DOWN, 900f, 900f))
        var x = 900f
        while (x > 200f) {
            x -= 50f
            door.dispatchTouchEvent(event(MotionEvent.ACTION_MOVE, x, 900f))
        }
        door.dispatchTouchEvent(event(MotionEvent.ACTION_UP, x, 900f))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        org.robolectric.shadows.ShadowLooper.getShadowMainLooper()
            .idleFor(java.time.Duration.ofMillis(400))

        assertNull(
            "the swipe did not close the bot page - something between his finger and the door " +
                "is eating the gesture",
            root.findViewWithTag<View>("bot-view-page")
        )
    }
}
