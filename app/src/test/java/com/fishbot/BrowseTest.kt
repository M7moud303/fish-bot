package com.fishbot

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import com.fishbot.render.Render

/** The browse page: accounts, then a deeper level, in the same material as every other page. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class BrowseTest {

    private fun shot(a: android.app.Activity, name: String) {
        val dm = a.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        a.window.decorView.draw(Canvas(bmp))
        FileOutputStream(Render.file("$name.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun browse() {
        com.fishbot.ui.PageTransition.enabled = false
        com.fishbot.ui.AppBackdrop.hue = 206f
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        while (com.fishbot.store.AccountStore.count(app) < 4) com.fishbot.store.AccountStore.add(app)
        val a = Robolectric.buildActivity(com.fishbot.ui.BrowseActivity::class.java).setup().get()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val content = a.findViewById<android.view.ViewGroup>(android.R.id.content)
        for (i in 0 until content.childCount) {
            val c = content.getChildAt(i)
            System.err.println("CHILD $i " + c.javaClass.simpleName + " " + c.width + "x" + c.height + " vis=" + c.visibility + " alpha=" + c.alpha + " bg=" + c.background)
            if (c is com.fishbot.ui.SoftBubblesView && c.width > 0) {
                val bb = Bitmap.createBitmap(c.width, c.height, Bitmap.Config.ARGB_8888)
                val cc = Canvas(bb)
                cc.drawColor(android.graphics.Color.BLACK)
                c.draw(cc)
                FileOutputStream(Render.file("bubbles-only.png")).use { bb.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        shot(a, "v161-browse-accounts")
        val intent = Intent(app, com.fishbot.ui.BrowseActivity::class.java)
            .putExtra("level", "account")
            .putExtra("account", com.fishbot.store.AccountStore.active(app))
        val b = Robolectric.buildActivity(com.fishbot.ui.BrowseActivity::class.java, intent).setup().get()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        shot(b, "v161-browse-account")
    }
}
