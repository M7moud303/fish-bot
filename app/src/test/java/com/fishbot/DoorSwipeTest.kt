package com.fishbot

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import com.fishbot.render.Render
import com.fishbot.store.AccountStore
import com.fishbot.store.BotConfig
import com.fishbot.store.BotConfigLoader
import com.fishbot.store.GameProfiles
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * The sideways drag that closes a page over home.
 *
 * This is the test that was missing while the swipe did not work: it drives a real drag through the
 * activity, on the door the shell actually built, and asserts the page is gone afterwards. It also
 * asserts the other half of the rule - a vertical drag is the page's scroll and must not close it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DoorSwipeTest {

    private fun openPage(): com.fishbot.ui.HomeActivity {
        val app = RuntimeEnvironment.getApplication()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(app, BotConfig.THEME_NIGHT)
        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().resume().get()
        val root = activity.window.decorView
        // His phone is Arabic: the drag that closes goes to the right.
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        activity.openEventsListPage()
        ShadowLooper.idleMainLooper()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        return activity
    }

    private fun drag(page: View, fromX: Float, fromY: Float, toX: Float, toY: Float, steps: Int = 6) {
        val down = SystemClock.uptimeMillis()
        fun event(action: Int, x: Float, y: Float, at: Long) =
            MotionEvent.obtain(down, at, action, x, y, 0)
        page.dispatchTouchEvent(event(MotionEvent.ACTION_DOWN, fromX, fromY, down))
        for (i in 1..steps) {
            val f = i.toFloat() / steps
            page.dispatchTouchEvent(
                event(
                    MotionEvent.ACTION_MOVE,
                    fromX + (toX - fromX) * f,
                    fromY + (toY - fromY) * f,
                    down + i * 16L
                )
            )
        }
        page.dispatchTouchEvent(event(MotionEvent.ACTION_UP, toX, toY, down + steps * 16L + 16L))
    }

    @Test
    fun aSidewaysDragClosesThePage() {
        val activity = openPage()
        val page = activity.pageOverHomeForTest()
        assertNotNull("the page should be standing over home", page)
        drag(page!!, fromX = 200f, fromY = 900f, toX = 760f, toY = 910f)
        ShadowLooper.idleMainLooper()
        org.robolectric.shadows.ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNull("the drag should have closed the page", activity.pageOverHomeForTest())
        activity.finish()
    }

    @Test
    fun aVerticalDragDoesNotCloseThePage() {
        val activity = openPage()
        val page = activity.pageOverHomeForTest()
        assertNotNull(page)
        drag(page!!, fromX = 500f, fromY = 400f, toX = 505f, toY = 1100f)
        ShadowLooper.idleMainLooper()
        org.robolectric.shadows.ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNotNull("a scroll is not a way out", activity.pageOverHomeForTest())
        activity.finish()
    }
}
