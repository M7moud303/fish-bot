package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Duration
import com.fishbot.render.Render

/**
 * The back move, photographed frame by frame through the app's own transition code.
 *
 * This exists because he could not see the animation on his phone: the only honest answer is a strip
 * of real frames taken while the page leaves, not a claim that the code animates. The harness drives
 * the same clock the Choreographer does, steps it 32ms at a time and draws the page after each step.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class BackFramesTest {

    private fun save(bmp: Bitmap, name: String) {
        FileOutputStream(Render.file("$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun backFrames() {
        com.fishbot.ui.AppBackdrop.hue = 206f
        // The move runs on the scheduler's clock here, so the frames can be stepped.
        com.fishbot.ui.PageTransition.clock = { SystemClock.uptimeMillis() * 1_000_000L }
        val a = Robolectric.buildActivity(com.fishbot.ui.MainActivity::class.java).setup().get()
        val dm = a.resources.displayMetrics
        val frames = ArrayList<Bitmap>()

        fun shoot(): Bitmap {
            val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
            a.window.decorView.draw(Canvas(bmp))
            return bmp
        }

        frames.add(shoot())
        // The page's own back: the same call the hardware back and the swipe make.
        // backToHome takes the "already moved" flag, so the test calls it the way the page does.
        // The page owns the back now: MainActivity only holds it. Reflect through the page.
        val page = com.fishbot.ui.MainActivity::class.java
            .getDeclaredField("page").apply { isAccessible = true }.get(a)
        page.javaClass
            .getDeclaredMethod("back").apply { isAccessible = true }
            .invoke(page)

        // One photograph per real frame the animation draws, so the strip is the move itself.
        val choreographer = android.view.Choreographer.getInstance()
        val grab = object : android.view.Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (frames.size >= 14) return
                frames.add(shoot())
                choreographer.postFrameCallback(this)
            }
        }
        choreographer.postFrameCallback(grab)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        val content = a.findViewById<View>(android.R.id.content)
        println("FRAMES tx=${content.translationX} alpha=${content.alpha} sx=${content.scaleX}")

        // One strip: frame 0, then every second frame of the move.
        val shown = frames.filterIndexed { i, _ -> i == 0 || i % 2 == 0 }
        val scale = 0.32f
        val w = (dm.widthPixels * scale).toInt()
        val h = (dm.heightPixels * scale).toInt()
        val pad = 10
        val strip = Bitmap.createBitmap(shown.size * (w + pad) + pad, h + pad * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(strip)
        canvas.drawColor(0xFF101014.toInt())
        var x = pad
        for (bmp in shown) {
            val small = Bitmap.createScaledBitmap(bmp, w, h, true)
            canvas.drawBitmap(small, x.toFloat(), pad.toFloat(), null)
            x += w + pad
        }
        save(strip, "back-frames")
    }
}
