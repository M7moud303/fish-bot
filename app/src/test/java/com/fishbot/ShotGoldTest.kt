package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import com.fishbot.render.Render

/** The 303 plate in place on the dark page, both variants, at 1x. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ShotGoldTest {

    private fun shot(v: View, path: String) {
        val dm = v.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        FileOutputStream(File(path)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHOT $path")
    }

    private fun findScroll(v: android.view.View): android.widget.ScrollView? {
        if (v is android.widget.ScrollView) return v
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) findScroll(v.getChildAt(i))?.let { return it }
        }
        return null
    }

    @Test
    fun gold() {
        com.fishbot.ui.NavTrace.enabled = false
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).create().get()
        a.window.decorView.measure(
            View.MeasureSpec.makeMeasureSpec(a.resources.displayMetrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(a.resources.displayMetrics.heightPixels, View.MeasureSpec.EXACTLY)
        )
        a.window.decorView.layout(0, 0, a.resources.displayMetrics.widthPixels, a.resources.displayMetrics.heightPixels)
        // Content under the bands: the page is scrolled so cards sit under both strips, then the
        // bands take their capture. A fog over empty black proves nothing.
        // The page id this used to look up is gone with the layout it came from, and the pair's value was
        // never used: the scroll below is found by walking the decor view. One fewer stale name to break
        // the build with.
        (a.window.decorView.findViewWithTag<android.view.View>("never") ?: run {
            val sv = findScroll(a.window.decorView)
            sv?.scrollTo(0, 220)
        })
        (a.findViewById<android.view.View>(android.R.id.content) as? android.view.ViewGroup)
            ?.let { root ->
                fun walk(v: android.view.View) {
                    if (v is com.fishbot.ui.EdgeFogView) v.refresh(a)
                    if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
                walk(root)
            }
        shot(a.window.decorView, Render.path("gold-a.png"))

        val b = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).create().get()
        b.window.decorView.measure(
            View.MeasureSpec.makeMeasureSpec(b.resources.displayMetrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(b.resources.displayMetrics.heightPixels, View.MeasureSpec.EXACTLY)
        )
        b.window.decorView.layout(0, 0, b.resources.displayMetrics.widthPixels, b.resources.displayMetrics.heightPixels)
        shot(b.window.decorView, Render.path("gold-b.png"))
    }
}
