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
 * The field, on every page, at two launches' worth of hue, so the randomised colour can be seen
 * and the contrast on each page checked against it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class Shot147Test {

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

    private fun home(tag: String) {
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        shot(a.window.decorView, Render.path("$tag-home.png"))
    }

    private fun settings(tag: String) {
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        shot(a.window.decorView, Render.path("$tag-settings.png"))
    }

    /** The state he actually screenshotted: settings with متقدم expanded. */
    @Test
    fun settingsAdvanced() {
        com.fishbot.ui.AppBackdrop.hue = 226f
        com.fishbot.ui.PageTransition.enabled = false
        RuntimeEnvironment.getApplication()
            .getSharedPreferences("settings_page", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("advanced_open", true).commit()
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        shot(a.window.decorView, Render.path("v149-settings-advanced.png"))
    }

    private fun gallery(tag: String) {
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.GalleryActivity::class.java).setup().get()
        shot(a.window.decorView, Render.path("$tag-gallery.png"))
    }

    private fun browse(tag: String) {
        com.fishbot.ui.PageTransition.enabled = false
        val i = Intent(RuntimeEnvironment.getApplication(), com.fishbot.ui.BrowseActivity::class.java)
            .putExtra(com.fishbot.ui.BrowseActivity.EXTRA_LEVEL, com.fishbot.ui.BrowseActivity.LEVEL_TREE)
        val a = Robolectric.buildActivity(com.fishbot.ui.BrowseActivity::class.java, i).setup().get()
        shot(a.window.decorView, Render.path("$tag-browse.png"))
    }

    @Test
    fun launchOne() {
        com.fishbot.ui.AppBackdrop.hue = 212f
        home("v147a"); settings("v147a"); gallery("v147a"); browse("v147a")
    }

    @Test
    fun launchTwo() {
        com.fishbot.ui.AppBackdrop.hue = 264f
        home("v147b"); settings("v147b"); gallery("v147b"); browse("v147b")
    }

    @Test
    fun midSlide() {
        com.fishbot.ui.AppBackdrop.hue = 232f
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        val page = a.findViewById<View>(com.fishbot.R.id.mainScrollView)
        page.translationX = -page.width * 0.55f
        shot(a.window.decorView, Render.path("v147-midslide.png"))
    }
}
