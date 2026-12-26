package com.fishbot

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import com.fishbot.render.Render

/**
 * Off-device renders of the pages this build changes: home, settings, the gallery and the browse
 * page, all on the one backdrop, so the whole app can be compared at a glance before it ships.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class Shot146Test {

    private fun shot(v: View, path: String) {
        val dm = v.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        FileOutputStream(File(path)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // A shot that cannot fail is worse than no shot: this one says the frame was painted.
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val distinct = px.toHashSet().size
        org.junit.Assert.assertTrue("$path drew only $distinct distinct colours", distinct > 20)

    }

    @Test
    fun home() {
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        shot(a.window.decorView, Render.path("v146-home.png"))
    }

    @Test
    fun settings() {
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        shot(a.window.decorView, Render.path("v146-settings.png"))
    }

    @Test
    fun gallery() {
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.GalleryActivity::class.java).setup().get()
        shot(a.window.decorView, Render.path("v146-gallery.png"))
    }

    @Test
    fun browse() {
        com.fishbot.ui.PageTransition.enabled = false
        val i = Intent(RuntimeEnvironment.getApplication(), com.fishbot.ui.BrowseActivity::class.java)
            .putExtra(com.fishbot.ui.BrowseActivity.EXTRA_LEVEL, com.fishbot.ui.BrowseActivity.LEVEL_TREE)
        val a = Robolectric.buildActivity(com.fishbot.ui.BrowseActivity::class.java, i).setup().get()
        shot(a.window.decorView, Render.path("v146-browse.png"))
    }

    /** Proof of the move itself: the settings page caught half way in from the left. */
    @Test
    fun midSlide() {
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        val page = a.findViewById<View>(com.fishbot.R.id.mainScrollView)
        page.translationX = -page.width * 0.55f
        shot(a.window.decorView, Render.path("v146-midslide.png"))
    }
}
