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

/**
 * What each layer of the card material costs, measured by drawing the real page over and over.
 *
 * This is Skia raster on this box, not a phone GPU: the numbers are for comparing one variant with
 * another, not for quoting as device frame times. Every variant draws the same tree, so the
 * difference between two lines is that one layer.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class FrameCostTest {

    private fun page(activity: () -> View): View = activity()

    private fun time(view: View, passes: Int = 40): Double {
        val w = view.width.coerceAtLeast(1)
        val h = view.height.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // warm up: first draw builds shaders, paths and baked bitmaps
        repeat(3) { view.draw(canvas) }
        val start = System.nanoTime()
        repeat(passes) { view.draw(canvas) }
        val ms = (System.nanoTime() - start) / 1e6 / passes
        bitmap.recycle()
        return ms
    }

    private fun home(): View {
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        return a.window.decorView
    }

    private fun variants(name: String, view: () -> View) {
        com.fishbot.ui.DrawCost.clear()
        com.fishbot.ui.DrawCost.bake = false
        com.fishbot.ui.DrawCost.halo = true; com.fishbot.ui.DrawCost.grain = true; com.fishbot.ui.DrawCost.glass = true
        val all = time(view())
        com.fishbot.ui.DrawCost.halo = false
        val noHalo = time(view())
        com.fishbot.ui.DrawCost.halo = true; com.fishbot.ui.DrawCost.grain = false
        val noGrain = time(view())
        com.fishbot.ui.DrawCost.grain = true; com.fishbot.ui.DrawCost.glass = false
        val noGlass = time(view())
        com.fishbot.ui.DrawCost.glass = true
        com.fishbot.ui.DrawCost.bake = true
        com.fishbot.ui.DrawCost.clear()
        val baked = time(view())
        println("COST $name all=%.2f noHalo=%.2f noGrain=%.2f noGlass=%.2f baked=%.2f ms/frame"
            .format(all, noHalo, noGrain, noGlass, baked))
        com.fishbot.ui.DrawCost.bake = true
        com.fishbot.ui.DrawCost.halo = true; com.fishbot.ui.DrawCost.grain = true; com.fishbot.ui.DrawCost.glass = true
    }

    @Test
    fun homeCost() = variants("home") { home() }

    // There was a second line here, "settings", and it measured this same page: its builder built
    // HomeActivity exactly as home() does, because the app has no settings screen of its own to build -
    // the word appears in HomeActivity only in a comment. Two identical lines read as a comparison
    // between two pages, which is the one thing these numbers are for, so the copy is gone. A settings
    // figure has to come from a real settings page, and there is none.
}
