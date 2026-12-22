package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View

/**
 * The band the floating pill lives in: the content behind it is blurred where it passes under,
 * and nothing else is drawn. No fill, no tint, no edge line, no bar: the page stays black and the
 * pill reads as its own object against it.
 *
 * The band is rendered from the page itself into a small bitmap and blurred there, outside the
 * draw pass, and only while the page is moving. A render node was tried first and drew nothing on
 * a real device: the framework refuses to draw an attached view into another view's recording
 * node, so the band stayed sharp behind the pill. This path draws the page the same way a
 * screenshot does, which always works.
 */
class BlurRegion @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    /** The scrolling view the band sits over. */
    var source: View? = null

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var band: Bitmap? = null
    private var lastAt = 0L

    init {
        isClickable = false
        isFocusable = false
    }

    /** Re-renders the band. Call it when the page moved. */
    fun refresh(force: Boolean = false) {
        if (visibility != VISIBLE || alpha <= 0f) return
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastAt < INTERVAL_MS) return
        lastAt = now
        capture()
        invalidate()
    }

    private fun capture() {
        val src = source ?: return
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        try {
            val bw = (w / DOWNSCALE).coerceAtLeast(1)
            val bh = (h / DOWNSCALE).coerceAtLeast(1)
            val bmp = band?.takeIf { it.width == bw && it.height == bh }
                ?: Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).also {
                    band?.recycle()
                    band = it
                }
            bmp.eraseColor(0xFF000000.toInt())
            val canvas = Canvas(bmp)
            canvas.scale(1f / DOWNSCALE, 1f / DOWNSCALE)
            canvas.translate(-src.left.toFloat(), -src.top.toFloat())
            src.draw(canvas)
            boxBlur(bmp)
        } catch (t: Throwable) {
            band?.recycle()
            band = null
        }
    }

    override fun onDraw(canvas: Canvas) {
        val bmp = band ?: return
        canvas.drawBitmap(bmp, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), paint)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        band?.recycle()
        band = null
    }

    private fun boxBlur(bmp: Bitmap) {
        val w = bmp.width
        val h = bmp.height
        val count = w * h
        val src = IntArray(count)
        val out = IntArray(count)
        bmp.getPixels(src, 0, w, 0, 0, w, h)
        pass(src, out, w, h, true)
        pass(out, src, w, h, false)
        bmp.setPixels(src, 0, w, 0, 0, w, h)
    }

    private fun pass(from: IntArray, to: IntArray, w: Int, h: Int, horizontal: Boolean) {
        val span = 2
        val total = (span * 2 + 1).toFloat()
        for (y in 0 until h) {
            for (x in 0 until w) {
                var a = 0
                var r = 0
                var g = 0
                var b = 0
                for (d in -span..span) {
                    val sx = if (horizontal) (x + d).coerceIn(0, w - 1) else x
                    val sy = if (horizontal) y else (y + d).coerceIn(0, h - 1)
                    val p = from[sy * w + sx]
                    a += p ushr 24 and 0xFF
                    r += p ushr 16 and 0xFF
                    g += p ushr 8 and 0xFF
                    b += p and 0xFF
                }
                to[y * w + x] =
                    ((a / total).toInt() shl 24) or
                        ((r / total).toInt() shl 16) or
                        ((g / total).toInt() shl 8) or
                        (b / total).toInt()
            }
        }
    }

    private companion object {
        const val DOWNSCALE = 6
        const val INTERVAL_MS = 90L
    }
}
