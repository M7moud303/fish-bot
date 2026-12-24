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
 * The settings card on a screen too short to show the whole page: before and after a scroll, in
 * one run. If the card is pinned it holds its place while the rows move under it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h560dp-xxhdpi")
class SettingsPinTest {

    private fun shot(v: View, path: String) {
        val dm = v.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        FileOutputStream(File(path)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun fog(v: View, a: android.app.Activity) {
        if (v is com.fishbot.ui.EdgeFogView) v.forceRefresh(a)
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) fog(v.getChildAt(i), a)
    }

    /**
     * The same frame twice: once with the base the field shipped with (pure black) and once with
     * the app's one background colour. Same scroll, same page, so the gutter and the wedge the
     * list's clip opens can be compared pixel for pixel.
     */
    /**
     * The blur below the card at two lengths he asked to choose between, same page, same scroll.
     * 1dp is 1/160 inch, so 5mm is 31.5dp and 7mm is 44.1dp whatever the screen's density is.
     */
    @Test
    fun tailPair() {
        val saved = com.fishbot.ui.EdgeFogView.regionTailDp
        try {
            com.fishbot.ui.AppBackdrop.hue = 226f
            com.fishbot.ui.PageTransition.enabled = false
            val a = Robolectric.buildActivity(com.fishbot.ui.MainActivity::class.java).setup().get()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            val dm = a.resources.displayMetrics
            val root = a.window.decorView
            fun lay() {
                root.measure(
                    View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
                )
                root.layout(0, 0, dm.widthPixels, dm.heightPixels)
                fog(root, a)
            }
            com.fishbot.ui.EdgeFogView.regionTailDp = 31.5f
            lay()
            shot(root, Render.path("tail-5mm.png"))
            com.fishbot.ui.EdgeFogView.regionTailDp = 44.1f
            lay()
            shot(root, Render.path("tail-7mm.png"))
        } finally {
            com.fishbot.ui.EdgeFogView.regionTailDp = saved
        }
    }

    @Test
    fun basePair() {
        try {
            com.fishbot.ui.AppBackdrop.hue = 226f
            com.fishbot.ui.PageTransition.enabled = false
            val a = Robolectric.buildActivity(com.fishbot.ui.MainActivity::class.java).setup().get()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            val dm = a.resources.displayMetrics
            val root = a.window.decorView
            fun lay() {
                root.measure(
                    View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
                )
                root.layout(0, 0, dm.widthPixels, dm.heightPixels)
                fog(root, a)
            }
            com.fishbot.ui.AppBackdrop.forceBlackBase = true
            lay()
            shot(root, Render.path("base-before.png"))
            com.fishbot.ui.AppBackdrop.forceBlackBase = false
            lay()
            shot(root, Render.path("base-after.png"))
        } finally {
            com.fishbot.ui.AppBackdrop.forceBlackBase = false
        }
    }

    @Test
    fun pinnedWhileScrolling() {
        com.fishbot.ui.AppBackdrop.hue = 226f
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.MainActivity::class.java).setup().get()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, dm.widthPixels, dm.heightPixels)
        fog(root, a)
        shot(root, Render.path("settings-pin-before.png"))
        val sv = a.findViewById<android.widget.ScrollView>(com.fishbot.R.id.mainScrollView)
        sv?.scrollTo(0, 520)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        root.layout(0, 0, dm.widthPixels, dm.heightPixels)
        fog(root, a)
        shot(root, Render.path("settings-pin-after.png"))
    }

    /**
     * The same page at the heavier radius, for the pair he picks from. Same scroll position, so the
     * frame holds the card's bottom edge and the first row's top edge together - a band over empty
     * background cannot show a difference, which is what made the earlier pair worthless.
     */
    @Test
    fun pinnedWhileScrollingHeavy() {
        try {
            com.fishbot.ui.EdgeFogView.defaultRadiusScale = 3
            com.fishbot.ui.AppBackdrop.hue = 226f
            com.fishbot.ui.PageTransition.enabled = false
            val a = Robolectric.buildActivity(com.fishbot.ui.MainActivity::class.java).setup().get()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            val dm = a.resources.displayMetrics
            val root = a.window.decorView
            root.measure(
                View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, dm.widthPixels, dm.heightPixels)
            fog(root, a)
            val sv = a.findViewById<android.widget.ScrollView>(com.fishbot.R.id.mainScrollView)
            sv?.scrollTo(0, 520)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            root.layout(0, 0, dm.widthPixels, dm.heightPixels)
            fog(root, a)
            shot(root, Render.path("settings-pin-heavy.png"))
        } finally {
            com.fishbot.ui.EdgeFogView.defaultRadiusScale = 1
        }
    }

    /**
     * The same frame with a heavier band: stronger haze and a taller band. This is the pair he
     * chooses from - the radius pair was the same picture, because the band shows an already
     * blurred capture and re-blurring it changes almost nothing.
     */
    @Test
    fun pinnedWhileScrollingFogHeavy() {
        try {
            com.fishbot.ui.EdgeFogView.defaultAlphaScale = 1.3f
            com.fishbot.ui.EdgeFogView.defaultHeightScale = 1.15f
            com.fishbot.ui.AppBackdrop.hue = 226f
            com.fishbot.ui.PageTransition.enabled = false
            val a = Robolectric.buildActivity(com.fishbot.ui.MainActivity::class.java).setup().get()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            val dm = a.resources.displayMetrics
            val root = a.window.decorView
            root.measure(
                View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, dm.widthPixels, dm.heightPixels)
            fog(root, a)
            val sv = a.findViewById<android.widget.ScrollView>(com.fishbot.R.id.mainScrollView)
            sv?.scrollTo(0, 520)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            root.layout(0, 0, dm.widthPixels, dm.heightPixels)
            fog(root, a)
            shot(root, Render.path("settings-pin-fogheavy.png"))
        } finally {
            com.fishbot.ui.EdgeFogView.defaultAlphaScale = 1f
            com.fishbot.ui.EdgeFogView.defaultHeightScale = 1f
        }
    }

    /**
     * The state before the corner work, from the same head and the same scroll: the band with no
     * corner cut and the haze at its old strength. Test-only - it flips the two fields on the live
     * views, so the picture is the old shape without touching what ships.
     */
    @Test
    fun pinnedWhileScrollingOldCorner() {
        com.fishbot.ui.AppBackdrop.hue = 226f
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.MainActivity::class.java).setup().get()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, dm.widthPixels, dm.heightPixels)
        fog(root, a)
        val sv = a.findViewById<android.widget.ScrollView>(com.fishbot.R.id.mainScrollView)
        sv?.scrollTo(0, 520)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        root.layout(0, 0, dm.widthPixels, dm.heightPixels)
        fog(root, a)
        val bands = ArrayList<com.fishbot.ui.EdgeFogView>()
        fun walk(v: View) {
            if (v is com.fishbot.ui.EdgeFogView) bands.add(v)
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        bands.forEach { it.cornerRadiusPx = 0f; it.alphaScale = 1f; it.forceRefresh(a) }
        root.layout(0, 0, dm.widthPixels, dm.heightPixels)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        shot(root, Render.path("settings-pin-oldcorner.png"))
    }
}
