package com.fishbot

import android.view.View
import com.fishbot.ui.HomeActivity
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Back closes the page standing over home, and it lets that page go on the way out.
 *
 * The door is added to the window's decor so its glass reaches the status bar, and the back path
 * looked for it inside the content area - so it found nothing, fell through to the exit prompt, and
 * left the page standing. Where it did find a page it removed the view directly, skipping the close
 * that detaches it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DoorBackTest {

    private fun home(): HomeActivity {
        val a = Robolectric.buildActivity(HomeActivity::class.java).create().start().get()
        val v: View = a.window.decorView
        val dm = v.resources.displayMetrics
        v.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        v.layout(0, 0, dm.widthPixels, dm.heightPixels)
        return a
    }

    @Test
    fun backClosesTheEventsDoor() {
        val a = home()
        a.openEventsListPage()
        assertNotNull("the door is standing over home", a.pageOverHomeForTest())
        a.onBackPressed()
        assertNull("back closes it instead of asking to leave the app", a.pageOverHomeForTest())
    }
}
