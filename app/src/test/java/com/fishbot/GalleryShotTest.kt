package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream
import java.time.Duration
import com.fishbot.render.Render

/** The gallery page with pictures in it, so its controls can be checked against pixels. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class GalleryShotTest {

    /**
     * The moment the picture is drawn at.
     *
     * A fixed instant, not the wall clock: the day sections read «النهاردة» / «امبارح» / a date and
     * an Arabic month, so a fixture stamped from `System.currentTimeMillis()` is a different picture
     * tomorrow, and the locale pin does not reach the month name. 26 Dec 2026, 14:00 in Cairo.
     */
    private val now = 1798286400000L

    private fun frames(): ArrayList<com.fishbot.capture.Frame> {
        val dir = Render.file("frames").apply { mkdirs() }
        val tones = intArrayOf(0xFF2C3E50.toInt(), 0xFF4A3B52.toInt(), 0xFF23303A.toInt(),
            0xFF3A2E2A.toInt(), 0xFF243447.toInt(), 0xFF2E3B33.toInt())
        val out = ArrayList<com.fishbot.capture.Frame>()
        for (i in 0 until 6) {
            val f = File(dir, "frame$i.jpg")
            if (!f.exists()) {
                val bmp = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                c.drawColor(tones[i % tones.size])
                c.drawCircle(180f, 300f, 120f, Paint().apply { color = 0x33FFFFFF; isAntiAlias = true })
                FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            }
            out.add(
                com.fishbot.capture.Frame(
                    Uri.fromFile(f), "frame$i.jpg", now - i * 60000L
                )
            )
        }
        return out
    }

    @Test
    fun theGalleryWithPictures() {
        com.fishbot.ui.PageTransition.enabled = false
        com.fishbot.ui.AppBackdrop.hue = 206f
        com.fishbot.ui.GalleryPage.previewFrames = frames()
        com.fishbot.ui.GalleryPage.clock = { now }
        com.fishbot.ui.GalleryPage.inlineDecode = true
        // The gallery is a window of its own now, so the render is the window: no deck, and no
        // second page inside one. previewFrames is what puts pictures in it without a capture.
        val a = Robolectric.buildActivity(com.fishbot.ui.GalleryActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        fun layout() {
            // measure() is a no-op when the specs have not changed, which is exactly the case on
            // the second pass, so the tree is forced first or nothing is ever measured again.
            a.window.decorView.forceLayout()
            a.window.decorView.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(dm.widthPixels, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(dm.heightPixels, android.view.View.MeasureSpec.EXACTLY)
            )
            a.window.decorView.layout(0, 0, dm.widthPixels, dm.heightPixels)
        }
        layout()
        // No sleep: the harness decodes inline and the posts are drained here, so the tiles are in
        // the tree before the picture is taken rather than "probably by now".
        ShadowLooper.getShadowMainLooper().idleFor(Duration.ofMillis(50))
        // The tiles arrive off the loader thread, so the window is laid out again after they do:
        // the first pass gives the grid its size and the second places its tiles.
        layout()
        ShadowLooper.idleMainLooper()
        layout()
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        a.window.decorView.draw(Canvas(bmp))
        FileOutputStream(Render.file("gallery-pictures.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val distinct = px.toHashSet().size
        org.junit.Assert.assertTrue(
            "the gallery with pictures drew only $distinct distinct colours - nothing was painted",
            distinct > 40
        )
        println("GALLERYSHOT done")
    }
}
