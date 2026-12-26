package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import com.fishbot.render.Render

/** The gallery page with frames in it, in the same material as every other page. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class GalleryTest {

    /** A fixed instant: the day sections read «النهاردة»/«امبارح»/a date, so the fixture cannot
     *  be stamped from the wall clock or the picture changes at midnight and at every month end. */
    private val NOW = 1798286400000L

    @Test
    fun gallery() {
        com.fishbot.ui.PageTransition.enabled = false
        com.fishbot.ui.AppBackdrop.hue = 206f
        val dir = Render.file("frames").apply { mkdirs() }
        val tones = intArrayOf(0xFF2C3E50.toInt(), 0xFF4A3B52.toInt(), 0xFF23303A.toInt(),
            0xFF3A2E2A.toInt(), 0xFF243447.toInt(), 0xFF2E3B33.toInt())
        val frames = ArrayList<com.fishbot.capture.Frame>()
        for (i in 0 until 6) {
            val f = File(dir, "frame$i.jpg")
            if (!f.exists()) {
                val bmp = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                c.drawColor(tones[i % tones.size])
                val p = Paint().apply { color = 0x33FFFFFF; isAntiAlias = true }
                c.drawCircle(180f, 300f, 120f, p)
                FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            }
            frames.add(com.fishbot.capture.Frame(Uri.fromFile(f), "frame$i.jpg", NOW - i * 60000L))
        }
        com.fishbot.ui.GalleryPage.previewFrames = frames
        com.fishbot.ui.GalleryPage.clock = { NOW }
        com.fishbot.ui.GalleryPage.inlineDecode = true
        val a = Robolectric.buildActivity(com.fishbot.ui.GalleryActivity::class.java).setup().get()
        org.robolectric.shadows.ShadowLooper.getShadowMainLooper()
            .idleFor(java.time.Duration.ofMillis(50))
        val grid = a.findViewById<android.widget.GridView>(com.fishbot.R.id.gridFrames)
        println("GRID children=" + grid.childCount + " adapterCount=" + grid.adapter?.count)
        val dm = a.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        a.window.decorView.draw(Canvas(bmp))
        FileOutputStream(Render.file("v161-gallery.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        // A render test that cannot fail is worse than no test: this one says the page actually
        // painted something. A blank frame is one or two colours; the gallery with its window, its
        // header and six tiles is dozens.
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val distinct = px.toHashSet().size
        org.junit.Assert.assertTrue(
            "the gallery drew only $distinct distinct colours - nothing was painted", distinct > 40
        )
    }
}
