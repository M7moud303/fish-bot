package com.fishbot.ui

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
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

    /** The no-capture field: two stops and a hairline, built once per height. */
    private val fieldPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var fieldForH = -1f
    private val edgePx = 1f * resources.displayMetrics.density
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (day) 0x14000000 else 0x14FFFFFF
    }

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
            // Nothing behind it yet - the first frames of the page, or a capture that came back
            // null. This used to be one flat fill, and on his phone that is exactly what the page
            // was: a near-black rectangle with no gradient, no edge and nothing that reads as a
            // surface, next to a home page built from lit glass. A page that has no page behind it
            // still has to look like a page, so the field is built the same way every other surface
            // is: a face that falls away from the light, and one hairline where the light lands.
            drawField(canvas, w.toFloat(), h.toFloat())
        }
    }

    /**
     * The field a page stands on when there is nothing to blur.
     *
     * Two stops of the page's own colour, the top one lifted by the same small step the glass uses,
     * and a hairline along the top edge at 8% white. It is not a blur and does not pretend to be
     * one - it is a surface, so the page reads as a made thing rather than as a missing feature.
     */
    private fun drawField(canvas: Canvas, w: Float, h: Float) {
        if (fieldPaint.shader == null || fieldForH != h) {
            fieldForH = h
            fieldPaint.shader = LinearGradient(
                0f, 0f, 0f, h,
                if (day) intArrayOf(0xFFFBFCFD.toInt(), 0xFFE9EBEF.toInt())
                else intArrayOf(0xFF1E2229.toInt(), 0xFF101317.toInt()),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, fieldPaint)
        // The light lands on the top edge, the way it does on every card in the app.
        canvas.drawRect(0f, 0f, w, edgePx, edgePaint)
    }
}
