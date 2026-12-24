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

/** Home alone, with a stopwatch at each stage so a slow stage is named instead of guessed. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ShotHomeTest {

    private fun mark(label: String, since: Long): Long {
        val now = System.currentTimeMillis()
        println("STAGE $label ${now - since}ms")
        return now
    }

    @Test
    fun home() {
        com.fishbot.ui.PageTransition.enabled = false
        var t = System.currentTimeMillis()
        val controller = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).create()
        t = mark("create", t)
        controller.start()
        t = mark("start", t)
        val a = controller.get()
        val v: View = a.window.decorView
        val dm = v.resources.displayMetrics
        v.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        t = mark("measure", t)
        v.layout(0, 0, dm.widthPixels, dm.heightPixels)
        t = mark("layout", t)
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        t = mark("draw", t)
        FileOutputStream(Render.file("v208-home.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        mark("write", t)
    }
}
