package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.FileOutputStream
import java.time.Duration
import com.fishbot.render.Render

/**
 * The two moves he asked for, photographed frame by frame.
 *
 * "حسن بقا الانيميشن" is judged by eye, and a still of a settled page says nothing about a move. So
 * these run the app's own animation code on the scheduler's clock and save a strip of real frames:
 * the window rising from the bottom edge, and a button answering a finger. Both write a strip and
 * the frames it was cut from, so the move can be looked at at normal speed rather than argued about.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class MotionFramesTest {

    private fun capture(v: View): Bitmap {
        val dm = v.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        return bmp
    }

    private fun save(bmp: Bitmap, name: String) {
        FileOutputStream(Render.file(name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // A motion frame that drew nothing proves nothing about motion.
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val distinct = px.toHashSet().size
        org.junit.Assert.assertTrue("$name drew only $distinct distinct colours", distinct > 20)
    }

    /** The frames side by side, half size, on the page's own colour, so the move reads in one look. */
    private fun strip(frames: List<Bitmap>, name: String) {
        val scale = 0.5f
        val w = (frames.first().width * scale).toInt()
        val h = (frames.first().height * scale).toInt()
        val pad = 12
        val out = Bitmap.createBitmap(frames.size * (w + pad) + pad, h + pad * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(0xFF14171C.toInt())
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        frames.forEachIndexed { i, f ->
            val dst = android.graphics.Rect(pad + i * (w + pad), pad, pad + i * (w + pad) + w, pad + h)
            c.drawBitmap(f, null, dst, paint)
        }
        save(out, name)
    }

    @Test
    fun theWindowRisesFromBelow() {
        com.fishbot.ui.PageTransition.enabled = true
        com.fishbot.ui.AppBackdrop.hue = 206f
        val a = Robolectric.buildActivity(com.fishbot.ui.GalleryActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        fun layout() {
            a.window.decorView.forceLayout()
            a.window.decorView.measure(
                View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
            )
            a.window.decorView.layout(0, 0, dm.widthPixels, dm.heightPixels)
        }
        // The rise starts on the first layout, which is where the window knows its own height.
        layout()
        val frames = ArrayList<Bitmap>()
        // 280ms over six frames: the bottom edge, then the page coming to rest.
        repeat(6) {
            frames.add(capture(a.window.decorView))
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(48, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
        frames.forEachIndexed { i, f -> save(f, "window-rise-$i.png") }
        strip(frames, "window-rise.png")
        println("MOTION rise frames=${frames.size}")
        com.fishbot.ui.PageTransition.enabled = false
    }

    @Test
    fun aButtonSinksUnderTheFinger() {
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val host = android.widget.FrameLayout(ctx)
        val button = android.widget.TextView(ctx).apply {
            text = "button"
            background = com.fishbot.ui.Surface.button(ctx)
            isClickable = true
        }
        host.addView(button, android.widget.FrameLayout.LayoutParams(520, 180).apply {
            leftMargin = 200
            topMargin = 300
        })
        host.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY)
        )
        host.layout(0, 0, 1080, 900)
        // One draw first: the material hangs the press on the view it is drawn on.
        host.draw(Canvas(Bitmap.createBitmap(1080, 900, Bitmap.Config.ARGB_8888)))
        val frames = ArrayList<Bitmap>()
        frames.add(capture(host))
        val now = SystemClock.uptimeMillis()
        button.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 460f, 390f, 0))
        // 90ms down over three frames, then the spring back.
        repeat(3) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(30, java.util.concurrent.TimeUnit.MILLISECONDS)
            frames.add(capture(host))
        }
        button.dispatchTouchEvent(
            MotionEvent.obtain(now, now + 100, MotionEvent.ACTION_UP, 460f, 390f, 0)
        )
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(120, java.util.concurrent.TimeUnit.MILLISECONDS)
        frames.add(capture(host))
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(200, java.util.concurrent.TimeUnit.MILLISECONDS)
        frames.add(capture(host))
        frames.forEachIndexed { i, f -> save(f, "button-press-$i.png") }
        strip(frames, "button-press.png")
        println("MOTION press frames=${frames.size}")
    }
}
