package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import com.fishbot.render.Render

/** The bubble on the kit's disc, in each of its four states, over the app's field. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class BubbleTest {

    @Test
    fun bubble() {
        val ctx = RuntimeEnvironment.getApplication()
        val d = ctx.resources.displayMetrics.density
        val size = (56 * d).toInt()
        val gap = (14 * d).toInt()
        val bmp = Bitmap.createBitmap(size * 4 + gap * 5, size + gap * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(0xFF10141A.toInt())
        for (state in 0..3) {
            val v = com.fishbot.capture.BubbleView(ctx).apply { this.state = state }
            v.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(size, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(size, android.view.View.MeasureSpec.EXACTLY)
            )
            v.layout(0, 0, size, size)
            canvas.save()
            canvas.translate((gap + state * (size + gap)).toFloat(), gap.toFloat())
            v.draw(canvas)
            canvas.restore()
        }
        FileOutputStream(Render.file("v157-bubble.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
