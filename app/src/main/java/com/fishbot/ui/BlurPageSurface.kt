package com.fishbot.ui

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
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

    /** The no-capture field: a small bitmap stretched back up, built once per height. */
    private var fieldCache: Bitmap? = null
    private var fieldForH = -1f
    private val edgePx = 1f * resources.displayMetrics.density
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (day) 0x14000000 else 0x14FFFFFF
    }

    /**
     * Refresh when the page arrives and whenever it comes back to the front.
     *
     * The 120ms throttle below is a rate limit, not a schedule: nothing was asking for a capture when
     * a page was first shown, so the first frames had no blur at all and fell to the field. A page
     * that appears now asks for its own capture.
     */
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ask()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == View.VISIBLE) ask()
    }

    private fun ask() {
        val activity = context as? Activity ?: return
        post { refresh(activity) }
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
            // surface, next to a home page built from lit glass.
            //
            // He asked for a real blur on every sub-page, so the field is not a fill: it is the
            // app's own field - a gradient and one pool of light - drawn small and stretched back up
            // with bilinear filtering, which is the same cheap blur the rest of the app is built on.
            // It is built once per size and drawn with nothing allocated per frame.
            drawField(canvas, w.toFloat(), h.toFloat())
        }
    }

    /**
     * The field a page stands on when there is nothing to blur yet.
     *
     * Not a fill: a small bitmap - the page's own colour as a gradient, with one pool of light in the
     * upper left like every card in the app - drawn back up to the surface's size with bilinear
     * filtering. Upsampling a 24x48 bitmap to a phone screen is a blur by construction, it costs one
     * draw, and it is built once per height.
     */
    private fun drawField(canvas: Canvas, w: Float, h: Float) {
        val bmp = fieldBitmap(h)
        src.set(0, 0, bmp.width, bmp.height)
        dst.set(0f, 0f, w, h)
        canvas.drawBitmap(bmp, src, dst, paint)
        // The light lands on the top edge, the way it does on every card in the app.
        canvas.drawRect(0f, 0f, w, edgePx, edgePaint)
    }

    private fun fieldBitmap(h: Float): Bitmap {
        fieldCache?.let { if (fieldForH == h) return it }
        val bw = 24
        val bh = 48
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val body = Paint(Paint.ANTI_ALIAS_FLAG)
        body.shader = LinearGradient(
            0f, 0f, 0f, bh.toFloat(),
            if (day) intArrayOf(0xFFFBFCFD.toInt(), 0xFFE9EBEF.toInt())
            else intArrayOf(0xFF262A31.toInt(), 0xFF0D1013.toInt()),
            null,
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), body)
        val light = Paint(Paint.ANTI_ALIAS_FLAG)
        light.shader = RadialGradient(
            bw * 0.3f, bh * 0.16f, bh * 0.55f,
            if (day) 0x40FFFFFF else 0x26FFFFFF,
            0x00FFFFFF,
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), light)
        fieldCache = bmp
        fieldForH = h
        return bmp
    }
}
