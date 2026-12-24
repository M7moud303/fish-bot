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
import com.fishbot.render.Render

/** The gallery page with pictures in it, so its controls can be checked against pixels. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class GalleryShotTest {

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
                    Uri.fromFile(f), "frame$i.jpg", System.currentTimeMillis() - i * 60000L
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
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper()
        a.buildSettingsForTest()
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
        val deck = (a.window.decorView.findViewById<android.view.ViewGroup>(android.R.id.content)
            ?.getChildAt(0) as? com.fishbot.ui.PageDeck) ?: error("no deck")
        deck.setProgressForTest(1f)
        a.openGalleryPage()
        ShadowLooper.idleMainLooper()
        Thread.sleep(500)
        ShadowLooper.idleMainLooper()
        deck.setProgressForTest(2f)
        ShadowLooper.idleMainLooper()
        Thread.sleep(400)
        ShadowLooper.idleMainLooper()
        // The page was added to the deck after the window's own layout pass, and nothing in the
        // harness runs another one on its own: without this the slot is never measured and the
        // grid paints from the corner over the page. Lay the window out again, twice, because the
        // first pass is what gives the grid its size and the second is what places its tiles.
        layout()
        ShadowLooper.idleMainLooper()
        layout()
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        a.window.decorView.draw(Canvas(bmp))
        FileOutputStream(Render.file("deck-gallery-pictures.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("GALLERYSHOT done")
    }
}
