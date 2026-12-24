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
 * The other three pages, drawn off-device the same way home is: created, not started, so nothing
 * waits on a resume that never comes.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ShotPagesTest {

    private fun shot(v: View, path: String) {
        val dm = v.resources.displayMetrics
        v.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        v.layout(0, 0, dm.widthPixels, dm.heightPixels)
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        FileOutputStream(File(path)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun settings() {
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.MainActivity::class.java).create().get()
        shot(a.window.decorView, Render.path("v212-settings.png"))
    }

    @Test
    fun browse() {
        com.fishbot.ui.PageTransition.enabled = false
        val i = Intent(RuntimeEnvironment.getApplication(), com.fishbot.ui.BrowseActivity::class.java)
            .putExtra(com.fishbot.ui.BrowseActivity.EXTRA_LEVEL, com.fishbot.ui.BrowseActivity.LEVEL_TREE)
        val a = Robolectric.buildActivity(com.fishbot.ui.BrowseActivity::class.java, i).create().get()
        shot(a.window.decorView, Render.path("v212-browse.png"))
    }

    @Test
    fun gallery() {
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.GalleryActivity::class.java).create().get()
        shot(a.window.decorView, Render.path("v212-gallery.png"))
    }
}
