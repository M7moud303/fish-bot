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

/**
 * The deck at rest and mid-drag, drawn as the phone would draw it: both pages in one window, both
 * fully painted, which is the thing that could not be photographed while the move was a window
 * animation.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h560dp-xxhdpi")
class ShotDeckTest {

    private fun findScroll(v: View): android.widget.ScrollView? {
        if (v is android.widget.ScrollView) return v
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) findScroll(v.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun shot(v: View, path: String) {
        val dm = v.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        FileOutputStream(File(path)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun mark(m: String) {
        Render.file("deck-trace.txt").appendText(m + "\n")
    }

    @Test
    fun scrolledPair() {
        com.fishbot.ui.AppBackdrop.hue = 226f
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        a.window.decorView.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        a.window.decorView.layout(0, 0, dm.widthPixels, dm.heightPixels)
        fun fog() {
            fun walk(v: View) {
                if (v is com.fishbot.ui.EdgeFogView) v.refresh(a)
                if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(a.window.decorView)
        }
        fog()
        shot(a.window.decorView, Render.path("pin-before.png"))
        findScroll(a.window.decorView)?.scrollTo(0, 520)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        a.window.decorView.layout(0, 0, dm.widthPixels, dm.heightPixels)
        fog()
        shot(a.window.decorView, Render.path("pin-after.png"))
    }

    @Test
    fun scrolledHome() {
        com.fishbot.ui.AppBackdrop.hue = 226f
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        a.window.decorView.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        a.window.decorView.layout(0, 0, dm.widthPixels, dm.heightPixels)
        val sv = findScroll(a.window.decorView)
        sv?.scrollTo(0, 520)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        fun walk(v: View) {
            if (v is com.fishbot.ui.EdgeFogView) v.refresh(a)
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        a.window.decorView.let { walk(it) }
        shot(a.window.decorView, Render.path("home-scrolled.png"))
    }

    @Test
    fun deckFrames() {
        mark("start")
        com.fishbot.ui.AppBackdrop.hue = 226f
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        mark("activity up")
        // The settings page is built from a posted runnable; the harness has to run it.
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        mark("looper idled")
        (a as? com.fishbot.ui.HomeActivity)?.buildSettingsForTest()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        mark("settings asked")
        val deck = a.window.decorView.findViewById<android.view.ViewGroup>(android.R.id.content)
            ?.getChildAt(0) as? com.fishbot.ui.PageDeck
        if (deck == null) {
            Render.file("deck-missing.txt").writeText("no deck in the content view")
            return
        }
        mark("deck found children=" + deck.settingsSlot.childCount)
        deck.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        deck.layout(0, 0, 1080, 2340)
        mark("laid out")
        for (p in listOf(0f, 0.5f)) {
            mark("frame ${p}")
            deck.setProgressForTest(p)
            deck.invalidate()
            shot(a.window.decorView, Render.path("deck-${(p * 100).toInt()}.png"))
        }
    }
}
