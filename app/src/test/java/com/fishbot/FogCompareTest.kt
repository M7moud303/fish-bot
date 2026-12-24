package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import com.fishbot.render.Render

/** The band as it is, and the heavier variant, side by side for him to choose from. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h560dp-xxhdpi")
class FogCompareTest {

    private fun shot(v: View, path: String) {
        val dm = v.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        java.io.FileOutputStream(java.io.File(path)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun bands(v: View, out: MutableList<com.fishbot.ui.EdgeFogView>) {
        if (v is com.fishbot.ui.EdgeFogView) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) bands(v.getChildAt(i), out)
    }

    private fun render(scale: Int, tag: String) {
        com.fishbot.ui.EdgeFogView.defaultRadiusScale = scale
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.MainActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper()
        val found = ArrayList<com.fishbot.ui.EdgeFogView>()
        bands(a.window.decorView, found)
        found.forEach { it.radiusScale = scale }
        val dm = a.resources.displayMetrics
        a.window.decorView.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        a.window.decorView.layout(0, 0, dm.widthPixels, dm.heightPixels)
        ShadowLooper.idleMainLooper()
        found.forEach { it.forceRefresh(a) }
        shot(a.window.decorView, Render.path("fog-$tag.png"))
    }

    @Test
    fun current() = render(1, "current")

    @Test
    fun heavy() = render(3, "heavy")
}
