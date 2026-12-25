package com.fishbot.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import java.io.File

/**
 * The game behind the page, blurred, with the gold bloom over it.
 *
 * His reference frames are a page over the game he is playing: the cards sit on a soft, dark,
 * out-of-focus picture rather than on a flat colour. The app already has that picture - it is the
 * same frame the capture path writes to filesDir/last.jpg for the settings preview - so this draws
 * that frame, softened, behind the page. With no frame on disk it draws nothing and the page's own
 * field shows through, which is what a fresh install looks like.
 *
 * The blur is a downscale-and-upscale rather than a kernel: a 12x reduction and a bilinear stretch
 * back is a few milliseconds once per frame change, and at this darkness the difference from a
 * real blur is not visible. It runs on a worker, never on the frame that draws it.
 */
class GameBackdrop(context: Context) : View(context) {

    private val d = resources.displayMetrics.density
    private var picture: Bitmap? = null
    private var loading = false
    private var loadedFor = -1L
    private var liveFor = -1L

    /**
     * A frame arrives about twice a second while a game runs, and nothing pushes it at the view:
     * the service has no reference to it. A light recheck is cheaper than a listener and cannot
     * leak one - it stops with the view and reads one volatile field when it runs.
     */
    private val recheck = object : Runnable {
        override fun run() {
            refresh()
            if (isAttachedToWindow) postDelayed(this, 500L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refresh()
        postDelayed(recheck, 500L)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(recheck)
        super.onDetachedFromWindow()
    }

    private val image = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    /** The scrim that keeps the page readable over any game: 70% black. */
    private val scrim = Paint().apply { color = 0xB3000000.toInt() }
    private val bloom = Paint(Paint.ANTI_ALIAS_FLAG)
    private var bloomFor = -1

    /**
     * Takes the newest frame there is. The live one first: the capture service hands each frame to
     * [LatestFrame] while this page is in front, so what sits behind the page is the game being
     * played. The file is the fallback - it is written only while the settings page is open, so on
     * a phone that has never opened settings there is nothing to draw until the first live frame
     * arrives, and the page shows its field, which is the right answer to having no picture.
     */
    fun refresh() {
        val live = LatestFrame.bitmap
        if (live != null && !live.isRecycled) {
            val v = LatestFrame.version
            if (v != liveFor) {
                liveFor = v
                picture = live
                invalidate()
            }
            return
        }
        val f = file() ?: return
        val stamp = f.lastModified()
        if (stamp == loadedFor || loading) return
        loading = true
        Thread {
            val bmp = runCatching {
                val raw = BitmapFactory.decodeFile(f.absolutePath) ?: return@runCatching null
                // 12x down and back up: the blur.
                val small = Bitmap.createScaledBitmap(
                    raw, (raw.width / 12).coerceAtLeast(1), (raw.height / 12).coerceAtLeast(1), true
                )
                if (small !== raw) raw.recycle()
                small
            }.getOrNull()
            // Not View.post: a view that is not attached to a window (the shot harness, and the
            // first moments of a cold start) queues that runnable until attach, so the decoded frame
            // is dropped and the page keeps the field. The main looper is there either way.
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                loading = false
                if (bmp != null) {
                    loadedFor = stamp
                    picture?.recycle()
                    picture = bmp
                    invalidate()
                }
            }
        }.start()
    }

    private fun file(): File? = File(context.filesDir, "last.jpg").takeIf { it.exists() }

    override fun onDraw(canvas: Canvas) {
        val bmp = picture
        if (bmp != null && !bmp.isRecycled) {
            // Fill the view without distorting: centre-crop the frame.
            val scale = maxOf(width.toFloat() / bmp.width, height.toFloat() / bmp.height)
            val w = bmp.width * scale
            val h = bmp.height * scale
            val left = (width - w) / 2f
            val top = (height - h) / 2f
            canvas.save()
            canvas.clipRect(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawBitmap(bmp, null, android.graphics.RectF(left, top, left + w, top + h), image)
            canvas.restore()
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrim)
        }
        // The bloom: it starts at the window's top edge, peaks about 60dp below it and is gone by
        // 130dp. A localised light behind the title, not a wash down the page. The gradient depends
        // on the view's width, not on the frame, so it is built when the width changes and not on
        // every draw - this view goes dirty whenever the page above it does, which during a swipe
        // is every frame, and building a shader there is a stutter he would feel and not name.
        if (bloomFor != width) {
            val peak = 60f * d
            val end = 130f * d
            bloom.shader = LinearGradient(
                0f, 0f, 0f, end,
                intArrayOf(0x00F0D078, 0x59F0D078, 0x1AF0D078, 0x00F0D078),
                floatArrayOf(0f, peak / end, 0.7f, 1f),
                Shader.TileMode.CLAMP
            )
            bloomFor = width
        }
        canvas.drawRect(0f, 0f, width.toFloat(), 130f * d, bloom)
    }
}
