package com.fishbot

import android.view.View
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import com.fishbot.render.Render

/**
 * What a scroll costs in captures. A capture is the whole page drawn small and blurred, so the
 * number of them is the number of times the app does that work - and it must not follow the finger.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h560dp-xxhdpi")
class CaptureCostTest {

    @Test
    fun scrollingDoesNotCapturePerFrame() {
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        a.window.decorView.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        a.window.decorView.layout(0, 0, dm.widthPixels, dm.heightPixels)
        val sv = findViewById(a.window.decorView)
        val before = com.fishbot.ui.CardBlur.captures
        // Forty scroll events, which is about a second of a thumb moving.
        for (i in 1..40) {
            sv?.scrollTo(0, i * 12)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
        val during = com.fishbot.ui.CardBlur.captures - before
        Render.file("capture-cost.txt").writeText(
            "captures during 40 scroll events: $during\n"
        )
        assertTrue("captures followed the scroll: $during", during <= 8)
    }

    private fun findViewById(v: View): android.widget.ScrollView? {
        if (v is android.widget.ScrollView) return v
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) findViewById(v.getChildAt(i))?.let { return it }
        }
        return null
    }
}
