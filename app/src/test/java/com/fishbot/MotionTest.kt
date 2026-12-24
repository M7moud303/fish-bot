package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.LinearLayout
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream
import java.time.Duration
import com.fishbot.render.Render

/** Frames of the entry motion, one per step of the clock, as proof it moves. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MotionTest {

    @Test
    fun accordionGrows() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val head = View(ctx).apply {
            background = com.fishbot.ui.Surface.row(ctx)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 120)
        }
        val row = View(ctx).apply {
            background = com.fishbot.ui.Surface.row(ctx)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 200)
        }
        root.addView(head)
        root.addView(row)
        val w = 600
        val h = 640
        root.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, w, h)
        com.fishbot.ui.Motion.expandHeight(row, 230L)
        var t = 0L
        listOf(0L, 40L, 60L, 60L, 120L).forEachIndexed { i, step ->
            if (step > 0) {
                t += step
                ShadowLooper.idleMainLooper(step, java.util.concurrent.TimeUnit.MILLISECONDS)
            }
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(android.graphics.Color.BLACK)
            root.draw(c)
            FileOutputStream(Render.file("accordion-$i.png")).use {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            println("accordion frame $i at ${t}ms height=${row.height}")
        }
    }

    @Test
    fun cardsSettleIn() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        repeat(3) {
            root.addView(View(ctx).apply {
                background = com.fishbot.ui.Surface.card(ctx)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 160
                ).apply { topMargin = 24 }
            })
        }
        val w = 600
        val h = 640
        root.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, w, h)
        com.fishbot.ui.Motion.settleIn(root)

        val steps = listOf(0L, 40L, 40L, 60L, 120L)
        var t = 0L
        steps.forEachIndexed { i, step ->
            if (step > 0) {
                t += step
                ShadowLooper.idleMainLooper(step, java.util.concurrent.TimeUnit.MILLISECONDS)
            }
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(android.graphics.Color.BLACK)
            root.draw(c)
            FileOutputStream(Render.file("motion-$i.png")).use {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            println("frame $i at ${t}ms")
        }
    }
}
