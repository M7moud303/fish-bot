package com.fishbot.ui

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.View

/**
 * A sub-page's own surface: a real blur of the page behind it, not a flat fill.
 *
 * The same capture-and-blur the 303 card uses - the view underneath is drawn small, blurred, and
 * stretched back over this page - with the page's own dark tint over it so the text on top stays
 * readable. Nothing here is a translucent grey pretending to be glass.
 */
class BlurPageSurface(context: Context) : View(context) {

    /** The page underneath this one. Without it the surface falls back to the flat field. */
    var source: View? = null

    private var bitmap: Bitmap? = null
    private var lastCaptureAt = 0L
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    // His rule, in his words: the page behind must read as a page, and its text must not be
    // readable. The blur stays strong - that is what makes the words unreadable - and the tint is
    // light enough for the page's own shapes to show through it.
    private val tint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x7314171C.toInt() }

    /**
     * Whether this page is on the light ground.
     *
     * Read from the theme when the surface is built, so every page that paints itself gets the same
     * answer without each one remembering to ask: the night tint is a dark wash over the blur and
     * the day tint is white over it, and a page that keeps the night wash inside a light window is a
     * black page in a white frame. The fallback field moves with it, so a page with nothing behind
     * it is the light field rather than the night one.
     */
    private val day: Boolean = Theme.isDay(context)

    init {
        if (day) tint.color = 0xB3FFFFFF.toInt()
    }
    private val src = Rect()
    private val dst = RectF()

    fun refresh(activity: Activity) {
        val under = source ?: return
        if (!isShown) return
        val now = System.currentTimeMillis()
        if (now - lastCaptureAt < 120L) return
        lastCaptureAt = now
        val fresh = CardBlur.captureView(under, this, 5)
        if (fresh != null) {
            bitmap?.recycle()
            bitmap = fresh
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val bmp = bitmap
        if (bmp != null && bmp.width > 1 && bmp.height > 1) {
            src.set(0, 0, bmp.width, bmp.height)
            dst.set(0f, 0f, w.toFloat(), h.toFloat())
            canvas.drawBitmap(bmp, src, dst, paint)
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), tint)
        } else {
            // No page behind it: the field's own colour, so the page is never blank white.
            canvas.drawColor(if (day) 0xFFF3F4F6.toInt() else 0xFF14171C.toInt())
        }
    }
}
