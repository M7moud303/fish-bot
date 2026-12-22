package com.fishbot

import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Counts what the page and the window manager hold. A tap must not leave anything behind: if the
 * number of views, or the number of windows, grows with every interaction, that growth is the
 * stack of rectangles he sees on his phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ViewCountTest {

    private fun countViews(v: View): Int {
        var total = 1
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) total += countViews(v.getChildAt(i))
        }
        return total
    }

    private fun overlayWindows(activity: android.app.Activity): Int {
        val wm = activity.getSystemService(WindowManager::class.java)
        return shadowOf(wm).views.size
    }

    @Test
    fun `taps do not leave views or windows behind`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val decor = activity.window.decorView
        val report = StringBuilder()
        val before = countViews(decor)
        val beforeWindows = overlayWindows(activity)
        report.append("start views=$before windows=$beforeWindows")

        // Ten interactions of the kind a finger makes: the primary pill, the rows, the switch,
        // and a full refresh after each one, which is what a tap triggers.
        val ids = intArrayOf(
            R.id.btnPrimary, R.id.rowBubble, R.id.rowRecord, R.id.rowGallery,
            R.id.rowA11y, R.id.rowOverlay, R.id.rowNotif
        )
        var round = 0
        repeat(10) {
            ids.forEach { id ->
                activity.findViewById<View>(id)?.performClick()
                round++
            }
            activity.runOnUiThread { }
        }
        val after = countViews(decor)
        val afterWindows = overlayWindows(activity)
        report.append(" after $round clicks: views=$after windows=$afterWindows")

        java.io.File("/tmp/render/viewcount.txt").writeText(report.toString())
        assertEquals("views grew with interaction: $report", before, after)
        assertEquals("windows leaked: $report", beforeWindows, afterWindows)
    }
}
