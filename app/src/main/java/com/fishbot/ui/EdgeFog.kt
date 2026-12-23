package com.fishbot.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Shader
import android.view.View

/**
 * Fog at the screen's own edge: the content under the band is blurred, and the blur dissolves into
 * the page instead of stopping at a line.
 *
 * The band does not invent a picture. It takes the same capture the 303 card takes - the page drawn
 * at a quarter of its size and blurred - and shows the slice that sits under it, masked by a
 * gradient so the edge is mist and the inner end is the page again. It refreshes when the page
 * stops scrolling, and it holds the last true frame while it moves.
 */
class EdgeFogView(activity: Activity, private val topEdge: Boolean) : View(activity) {

    private val capture = Paint(Paint.FILTER_BITMAP_FLAG)
    private val mask = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private var bitmap: Bitmap? = null
    private var builtForH = -1
    private val src = Rect()
    private val dst = Rect()

    init {
        isClickable = false
        isFocusable = false
        isEnabled = false
    }

    /** Takes a fresh capture of the page as it is now. */
    fun refresh(activity: Activity) {
        bitmap = CardBlur.capturePage(activity, this)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (h != builtForH) {
            builtForH = h
            mask.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                if (topEdge) intArrayOf(Color.BLACK, Color.BLACK, Color.TRANSPARENT)
                else intArrayOf(Color.TRANSPARENT, Color.BLACK, Color.BLACK),
                if (topEdge) floatArrayOf(0f, 0.45f, 1f) else floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        // A red band while there is no capture: it proves where the band actually is. Removed as
        // soon as the capture is verified.
        val bmp = bitmap
        if (bmp == null) {
            val red = Paint().apply { color = 0x80FF0000.toInt() }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), red)
            return
        }
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val loc = IntArray(2)
        getLocationInWindow(loc)
        val scale = CardBlur.CAPTURE_SCALE
        val topInBitmap = (loc[1] * scale).toInt().coerceIn(0, (bmp.height - 1).coerceAtLeast(0))
        val bottomInBitmap = ((loc[1] + h) * scale).toInt().coerceIn(topInBitmap + 1, bmp.height)
        src.set(0, topInBitmap, bmp.width, bottomInBitmap)
        dst.set(0, 0, w, h)
        val layer = canvas.saveLayer(0f, 0f, w.toFloat(), h.toFloat(), null)
        canvas.drawBitmap(bmp, src, dst, capture)
        // A light wash of the page colour so the blur dissolves into the page at the inner end.
        // Light, not heavy: the blur has to stay readable through it.
        val wash = Paint().apply { color = 0x4D0B0B0E }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), wash)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), mask)
        canvas.restoreToCount(layer)
    }
}
