package com.fishbot

import android.view.View
import android.view.ViewGroup
import com.fishbot.record.AutoRecord
import com.fishbot.record.EventRecorder
import com.fishbot.store.EventRows
import com.fishbot.ui.BrowsePage
import com.fishbot.ui.HomeActivity
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The page's own back stops the teach that belongs to it.
 *
 * The chevron and the swipe both stop it before the page goes; the page's own back closed the door
 * and nothing else. On Android 13 and up that is the door the back gesture takes - the page registers
 * its callback after home does, and the platform calls the most recently registered one - so the
 * gesture left a recording running with the page that started it gone, and nothing stopped it after
 * that: the ownership check means no later page can claim it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PageCloseTeachTest {

    private fun setField(owner: Class<*>, instance: Any, name: String, value: Any?) {
        owner.getDeclaredField(name).apply { isAccessible = true }.set(instance, value)
    }

    @After
    fun noTeachLeft() {
        setField(AutoRecord::class.java, AutoRecord, "recordTarget", null)
        setField(EventRecorder::class.java, EventRecorder, "active", false)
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

    private fun findBrowse(v: View): BrowsePage? = when (v) {
        is BrowsePage -> v
        is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { findBrowse(v.getChildAt(it)) }
        else -> null
    }

    @Test
    fun thePagesOwnBackStopsItsTeach() {
        val a = home()
        // A teach the tree owns, in the state a live one leaves behind: the recorder on, and a target
        // that names the page it was started from.
        setField(EventRecorder::class.java, EventRecorder, "active", true)
        setField(
            AutoRecord::class.java, AutoRecord, "recordTarget",
            AutoRecord.RecordTarget(
                isRow = false,
                id = "mode-a",
                side = EventRows.KIND_PLAY,
                name = "",
                page = HomeActivity.TREE_TAG
            )
        )
        a.openTreePage()
        val door = a.pageOverHomeForTest()
        assertNotNull("the tree is standing over home", door)
        val page = findBrowse(door!!)
        assertNotNull("the page is inside the door, under its backdrop", page)

        // The route the platform's back callback takes, without the dispatcher.
        page!!.back()

        assertNull("the door is gone", a.pageOverHomeForTest())
        assertFalse(
            "the teach went with the page that owned it, instead of recording with no page",
            AutoRecord.hasTarget()
        )
    }
}
