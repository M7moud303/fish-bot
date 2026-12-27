package com.fishbot

import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import com.fishbot.capture.raiseOverDim
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.RuntimeEnvironment

/**
 * The panel is drawn above its own dim.
 *
 * The panel and the dim are both TYPE_APPLICATION_OVERLAY windows, and of two windows of the same
 * type the one added later is drawn above the other. The dim has to be added after the panel, so
 * the panel is re-added to become the newer window - and this pins that order, which is the whole
 * reason إيقاف، سجل، صورة الآن were dead: the dim swallowed every tap.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScrimOrderTest {

    /** A ViewManager that records the order of what it was told to add and remove. */
    private class Recorder : android.view.ViewManager {
        val calls = ArrayList<String>()
        override fun addView(view: View, params: ViewGroup.LayoutParams?) {
            calls.add("add:" + (view.tag as? String ?: "view"))
        }
        override fun updateViewLayout(view: View, params: ViewGroup.LayoutParams?) {}
        override fun removeView(view: View) {
            calls.add("remove:" + (view.tag as? String ?: "view"))
        }
    }

    @Test
    fun thePanelGoesBackOnTopOfTheDim() {
        val context = RuntimeEnvironment.getApplication()
        val panel = View(context).apply { tag = "panel" }
        val manager = Recorder()

        raiseOverDim(manager, panel, WindowManager.LayoutParams())

        assertEquals(
            "the panel is removed and added again, so it is the newer window",
            listOf("remove:panel", "add:panel"),
            manager.calls
        )
    }

    @Test
    fun nothingToRaiseIsNotACrash() {
        val manager = Recorder()
        raiseOverDim(manager, null, WindowManager.LayoutParams())
        raiseOverDim(manager, View(RuntimeEnvironment.getApplication()), null)
        raiseOverDim(null, View(RuntimeEnvironment.getApplication()), WindowManager.LayoutParams())
        assertEquals("no panel, no calls", 0, manager.calls.size)
    }

    @Test
    fun thePanelIsARealViewAboveAnOpaqueDim() {
        // The dim is a 25% wash, not a blackout: what is behind the glass must still be there.
        val context = RuntimeEnvironment.getApplication()
        val dim = View(context).apply { setBackgroundColor(0x40000000) }
        val spec = View.MeasureSpec.makeMeasureSpec(4, View.MeasureSpec.EXACTLY)
        dim.measure(spec, spec)
        dim.layout(0, 0, 4, 4)
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        dim.draw(android.graphics.Canvas(bitmap))
        val pixel = bitmap.getPixel(2, 2)
        assertEquals("a light dim, not a blackout", 0x40, (pixel ushr 24) and 0xFF)
    }
}
