package com.fishbot.ui

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/**
 * A soft patch of haze under floating text: the page beneath, blurred, with no plate and no rim.
 *
 * "Light haze" is the whole point - the edges fall away on every side, so it reads as air rather
 * than as a card the text is sitting on.
 */
class HazePatch(context: Context) : View(context) {

    /** The page this haze photographs. */
    var source: View? = null
    private var bitmap: Bitmap? = null
    private var lastCaptureAt = 0L
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val src = Rect()
    private val dst = RectF()

    fun refresh(activity: Activity) {
        val under = source ?: return
        if (!isShown) return
        val now = System.currentTimeMillis()
        if (now - lastCaptureAt < 150L) return
        lastCaptureAt = now
        val fresh = CardBlur.captureView(under, this, 4)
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
        val bmp = bitmap ?: return
        if (bmp.width < 2 || bmp.height < 2) return
        // The patch, laid down inside a layer so the fade can be punched into its own alpha.
        val layer = canvas.saveLayer(0f, 0f, w.toFloat(), h.toFloat(), null)
        val here = IntArray(2)
        getLocationInWindow(here)
        val there = IntArray(2)
        source?.getLocationInWindow(there)
        val scale = CardBlur.CAPTURE_SCALE
        val left = ((here[0] - there[0]) * scale).toInt().coerceIn(0, (bmp.width - 2).coerceAtLeast(0))
        val top = ((here[1] - there[1]) * scale).toInt().coerceIn(0, (bmp.height - 2).coerceAtLeast(0))
        src.set(
            left, top,
            (left + (w * scale).toInt()).coerceIn(left + 1, bmp.width),
            (top + (h * scale).toInt()).coerceIn(top + 1, bmp.height)
        )
        dst.set(0f, 0f, w.toFloat(), h.toFloat())
        canvas.drawBitmap(bmp, src, dst, paint)
        // Everything outside the middle falls away: no edge, so it never reads as a plate.
        fade.shader = RadialGradient(
            w / 2f, h / 2f, maxOf(w, h) * 0.62f,
            intArrayOf(0xFF000000.toInt(), 0xCC000000.toInt(), 0x00000000),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        fade.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fade)
        fade.xfermode = null
        canvas.restoreToCount(layer)
    }
}
