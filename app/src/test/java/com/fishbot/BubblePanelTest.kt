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

/** The bubble's panel on the kit's squircle, over the same field the app wears. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class BubblePanelTest {

    @Test
    fun panel() {
        com.fishbot.ui.AppBackdrop.hue = 206f
        val svc = Robolectric.buildService(com.fishbot.capture.BubbleService::class.java).create().get()
        val build = com.fishbot.capture.BubbleService::class.java
            .getDeclaredMethod("buildPanel").apply { isAccessible = true }
        val panel = build.invoke(svc) as View
        val w = (320 * svc.resources.displayMetrics.density).toInt()
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        panel.layout(0, 0, w, panel.measuredHeight)
        val h = panel.measuredHeight
        // The panel floats over whatever is on the phone; for the sample it is drawn on the app's own
        // field - the same black with the two glows - so the glass is judged against our own surface.
        val pageW = svc.resources.displayMetrics.widthPixels
        val pageH = svc.resources.displayMetrics.heightPixels
        val page = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
        val pageCanvas = Canvas(page)
        val field = com.fishbot.ui.AppBackdrop.field()
        field.setBounds(0, 0, pageW, pageH)
        field.draw(pageCanvas)
        val bmp = Bitmap.createBitmap(pageW, h + 80, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawBitmap(page, 0f, -(pageH - h) / 2f + 40f, null)
        canvas.translate(((pageW - w) / 2).toFloat(), 40f)
        panel.draw(canvas)
        FileOutputStream(Render.file("v157-panel.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
