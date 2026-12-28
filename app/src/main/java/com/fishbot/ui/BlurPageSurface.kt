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
 * The surface every sub-page stands on: one look, the same on all of them.
 *
 * What is behind a sub-page is home, with its cards, so a gentle blur of it reads as grey rectangles
 * stacked down the page - recognisable shapes, which is the worst of both worlds. He asked for glass on
 * every sub-page, so this surface photographs what is behind it and blurs it hard enough that the shapes
 * become texture, then lays a scrim over it so text sits on something predictable whatever home happened
 * to be showing. The page's own content is drawn above all of it and is never in the capture: the capture
 * is of `host`, the activity's content view, and this surface and the page are both siblings of it.
 *
 * With no capture yet - the first frames - the field below stands in, and it is a field rather than a
 * flat fill so the page never reads as a missing feature.
 */
class BlurPageSurface(context: Context) : View(context) {

    private companion object {
        /**
         * The capture's blur radius. The cards use 6 on a field; this is over a whole page of home, and
         * at 6 his frame showed home's cards as grey rectangles. 16 is the number that turns them into
         * texture rather than shapes.
         */
        const val HARD_BLUR = 16
    }

    /**
     * The page underneath this one. Kept for the callers that set it; nothing is photographed now - see
     * the class comment. The field is the same whether there is a page behind this one or not.
     */
    var source: View? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    /** The capture, blurred. Kept as the last good one while a newer one is not ready. */
    private var bitmap: Bitmap? = null
    private var lastCaptureAt = 0L

    /**
     * The scrim over the blurred capture.
     *
     * What is behind a sub-page is home, and home is busy: cards, numerals, a gold field. A hard blur
     * turns that into texture but not into a predictable tone, so text over it would read differently on
     * every page. This is the same darkness at 55% that the bands already use, and it is what makes the
     * page legible rather than merely blurred.
     */
    private val scrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (day) 0x8CFFFFFF.toInt() else 0x8C0E1114.toInt()
    }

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
     * Nothing to do: this surface does not photograph anything any more. Kept because every page calls
     * it, and a call site that has to know which surface it is standing on is a call site that can get
     * it wrong.
     */
    fun refresh(activity: Activity) {
        val under = source ?: return
        if (!isShown) return
        val now = System.currentTimeMillis()
        if (now - lastCaptureAt < 120L) return
        lastCaptureAt = now
        // Much harder than the cards' blur: the cards sit on a field, this sits on a whole page.
        val fresh = CardBlur.captureView(under, this, HARD_BLUR)
        if (fresh != null) {
            bitmap?.recycle()
            bitmap = fresh
        }
        invalidate()
    }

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

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled && bmp.width > 1 && bmp.height > 1) {
            src.set(0, 0, bmp.width, bmp.height)
            dst.set(0f, 0f, w.toFloat(), h.toFloat())
            canvas.drawBitmap(bmp, src, dst, paint)
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrim)
        } else {
            // No capture yet: a field, never a flat fill.
            drawField(canvas, w.toFloat(), h.toFloat())
        }
    }

    /** The field a page stands on: the read page's own, on every page. */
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
