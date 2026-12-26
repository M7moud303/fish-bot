package com.fishbot

import androidx.test.core.app.ApplicationProvider
import com.fishbot.render.Render
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What one page capture costs at the scale the glass now uses.
 *
 * The capture is the page drawn small, blurred and kept: it happens once per page open and once per
 * settle, never per frame. He judges the blur by eye, so the number that matters is "does this land
 * with the page", and 250ms is the line - a finer blur that lands late is worse than a coarser one
 * that lands with the page.
 *
 * This is a software renderer, not his phone: it is a floor and a warning, not the device's number.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class BlurCostTest {

    @Test
    fun aCaptureFitsInThePageOpen() {
        ApplicationProvider.getApplicationContext<android.app.Application>()
        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().resume().get()
        val root = activity.window.decorView
        root.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(1920, android.view.View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)

        val list = findScroll(root)
        assertTrue("home has no page to capture", list != null)
        val glass = com.fishbot.ui.PageGlass.hostFor(list!!)
        assertTrue("the page has no glass to capture into", glass != null)

        // The assertion that would have caught the regression: the capture has to be taken at the
        // scale the readers map with. A quarter-scale capture read as a half draws the wrong part of
        // the page, stretched, and falls back to a plain fill at the edges.
        glass!!.captureNow(force = true)
        val shot = glass.bitmap
        assertTrue("the page has no capture", shot != null)
        val expected = (list.width * com.fishbot.ui.PageGlass.SCALE).toInt()
        assertTrue(
            "the capture is ${shot!!.width}px wide for a ${list.width}px page at scale " +
                "${com.fishbot.ui.PageGlass.SCALE}, so the readers and the capture disagree",
            kotlin.math.abs(shot.width - expected) <= 2
        )
        // The bottom of the page has to be inside the bitmap too: a rectangle mapped into a capture
        // that is too small runs out part-way down and every surface below falls back to a plain
        // fill, which is what the lower half of his page looked like.
        val expectedH = (list.height * com.fishbot.ui.PageGlass.SCALE).toInt()
        assertTrue(
            "the capture is ${shot.height}px tall for a ${list.height}px page - the lower half of " +
                "the page maps outside it",
            kotlin.math.abs(shot.height - expectedH) <= 2
        )

        val times = ArrayList<Long>()
        repeat(5) {
            val at = System.nanoTime()
            glass!!.captureNow(force = true)
            times.add((System.nanoTime() - at) / 1_000_000L)
        }
        val sorted = times.sorted()
        val median = sorted[sorted.size / 2]
        val line = "blur capture at scale ${com.fishbot.ui.PageGlass.SCALE}, radius " +
            "${com.fishbot.ui.PageGlass.BLUR}: median ${median}ms of ${times}"
        println(line)
        Render.file("blur-cost.txt").writeText(line + "\n")
        assertTrue("a capture took ${median}ms, and the page open has room for 250", median <= 250)
    }

    private fun findScroll(v: android.view.View): android.view.View? = when (v) {
        is android.widget.ScrollView -> v
        is android.view.ViewGroup -> (0 until v.childCount)
            .firstNotNullOfOrNull { findScroll(v.getChildAt(it)) }
        else -> null
    }
}
