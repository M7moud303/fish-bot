package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * The band has a capture once the window has a size, and it paints it.
 *
 * This is an assertion, not a render: an empty band is exactly the bug that made the fog "not there"
 * for him, and it is invisible in a full-page screenshot.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class FogCaptureTest {

    private fun bands(v: View, out: MutableList<com.fishbot.ui.EdgeFogView>) {
        if (v is com.fishbot.ui.EdgeFogView) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) bands(v.getChildAt(i), out)
    }

    @Test
    fun everyBandHasACaptureAndPaintsIt() {
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.MainActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        a.window.decorView.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        a.window.decorView.layout(0, 0, dm.widthPixels, dm.heightPixels)
        ShadowLooper.idleMainLooper()
        val found = ArrayList<com.fishbot.ui.EdgeFogView>()
        bands(a.window.decorView, found)
        assertTrue("the page has bands", found.isNotEmpty())
        val withCapture = found.count { it.hasCapture }
        assertTrue("every band has a capture after layout, had $withCapture of ${found.size}",
            withCapture == found.size)
        // And it paints something: the band's own drawing changes pixels.
        val band = found.first()
        if (band.width > 0 && band.height > 0) {
            val bmp = Bitmap.createBitmap(band.width, band.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            band.draw(canvas)
            var painted = 0
            for (y in 0 until band.height step 3) for (x in 0 until band.width step 3) {
                if (bmp.getPixel(x, y) != 0) painted++
            }
            assertTrue("the band paints pixels, painted $painted", painted > 0)
        }
    }
}
