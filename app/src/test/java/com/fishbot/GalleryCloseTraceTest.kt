package com.fishbot

import android.view.View
import com.fishbot.ui.GalleryPage
import com.fishbot.ui.HomeActivity
import com.fishbot.ui.NavTrace
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The gallery's own back door opens no move over home.
 *
 * The page began a trace step for its close on every host. Over home there is no window to finish:
 * the door takes the view out and home is already the page on screen, so nothing resumes and
 * nothing ends the step. It sat live until the 1500ms limit, the exported log wrote the exit down
 * as a page that did not appear, and the next move was counted as a double start it never had.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class GalleryCloseTraceTest {

    @Before
    fun traceOn() {
        NavTrace.enabled = true
    }

    @After
    fun traceOff() {
        // The trace is one object for the whole suite, and the rest of it leaves it off.
        NavTrace.enabled = false
    }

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

    private fun find(v: View): GalleryPage? = when (v) {
        is GalleryPage -> v
        is android.view.ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
        else -> null
    }

    @Test
    fun thePagesOwnBackOverHomeOpensNoStep() {
        val a = home()
        a.openGalleryPage()
        val page = find(a.pageOverHomeForTest()!!)
        assertNotNull("the gallery is standing over home", page)

        val before = NavTrace.overlaps
        // The platform's own back route, without the dispatcher: the page's callback calls this.
        page!!.back()

        assertNull("the door is gone", a.pageOverHomeForTest())
        // A step left live by that close would be counted as a double start when the next move
        // begins - a number in the log for something that never happened.
        NavTrace.begin("فحص", NavTrace.Source.TAP, 200L, "test")
        assertEquals(
            "a door close is not a move still running when the next one starts",
            before, NavTrace.overlaps
        )
        NavTrace.deckRested()
    }
}
