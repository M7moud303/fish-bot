package com.fishbot.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView

/**
 * A fixed frosted band: real blur of the page under it, a scrim, and a hairline edge.
 *
 * His words, twice: «حط فوق ضباب ... و نزله لتحت و العنوان عليه ... حط تحته طبقه سوده شويه تميزه عن
 * الصفحه» and then for the bottom «و حول الكارت ضباب». The page scrolls under these bands, so the
 * band is not a colour laid over the page - it is the page, captured and blurred, with a little
 * darkness on top so the words in it stay readable over anything.
 *
 * The capture is throttled: a band is redrawn whenever the list under it moves, and photographing
 * the page on every frame of a scroll would cost more than the scroll itself.
 */
class FrostBand(context: Context, private val scrim: Int, private val hairlineAt: Int) : View(context) {

    /** The view the band photographs: the page's own content. */
    var source: View? = null
        set(value) {
            field = value
            // The band photographs the page under it; without this it kept the first frame and the
            // blur froze while the list scrolled past. Anything scrollable tells it to shoot again.
            (value as? android.widget.ScrollView)?.setOnScrollChangeListener { _, _, _, _, _ ->
                invalidateCapture()
            }
        }

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val scrimPaint = Paint()
    private val hairline = Paint().apply { color = 0x1AFFFFFF }
    private val src = Rect()
    private val dst = RectF()
    private var captured: Bitmap? = null
    private var capturedAt = 0L
    private var lastY = Int.MIN_VALUE

    init {
        scrimPaint.color = scrim
        setWillNotDraw(false)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val host = source
        val now = android.os.SystemClock.uptimeMillis()
        val moved = host != null && host is android.widget.ScrollView && host.scrollY != lastY
        val stale = now - capturedAt > FRESH_MS
        if (host != null && (captured == null || moved || stale)) {
            captured = CardBlur.captureView(host, this, BLUR)
            capturedAt = now
            if (host is android.widget.ScrollView) lastY = host.scrollY
        }
        val bmp = captured
        if (bmp != null && !bmp.isRecycled && bmp.width > 1 && bmp.height > 1) {
            // The band's own place in the capture, so it shows the pixels that are actually under it.
            val top = top - (host?.top ?: 0)
            val scaleX = bmp.width.toFloat() / (host?.width ?: w).coerceAtLeast(1)
            val scaleY = bmp.height.toFloat() / (host?.height ?: h).coerceAtLeast(1)
            src.set(
                0,
                (top * scaleY).toInt().coerceIn(0, bmp.height - 1),
                bmp.width,
                ((top + h) * scaleY).toInt().coerceIn(1, bmp.height)
            )
            dst.set(0f, 0f, w.toFloat(), h.toFloat())
            canvas.drawBitmap(bmp, src, dst, paint)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrimPaint)
        canvas.drawRect(0f, hairlineAt.toFloat() - 1f, w.toFloat(), hairlineAt.toFloat(), hairline)
    }

    /** Called by the shell when the list under the band moves. */
    fun invalidateCapture() {
        capturedAt = 0L
        invalidate()
    }

    private companion object {
        const val BLUR = 14
        const val FRESH_MS = 120L
    }
}

/**
 * The one band structure every page over home wears: a frosted top band with the page's title in it,
 * a frosted bottom band, and nothing drawn over the list unblurred.
 */
object PageBands {

    /** The top band's height: deep enough for a 26sp title to sit low in it with air above. */
    const val TOP_DP = 132
    const val BOTTOM_DP = 84

    fun top(context: Context): FrostBand = FrostBand(context, scrim = 0x8C000000.toInt(), hairlineAt = (TOP_DP * context.resources.displayMetrics.density).toInt())

    fun bottom(context: Context): FrostBand = FrostBand(context, scrim = 0x73000000.toInt(), hairlineAt = 0)

    /**
     * The title, sitting low in the band. It is drawn by the shell, not by the page, because a title
     * the page draws scrolls with the page - which is exactly what he circled.
     */
    fun title(context: Context, text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(Color.WHITE)
        textSize = 26f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        gravity = android.view.Gravity.CENTER
        setShadowLayer(20f, 0f, 0f, 0xE6000000.toInt())
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = android.view.Gravity.TOP
            topMargin = ((TOP_DP - 56) * context.resources.displayMetrics.density).toInt() +
                FloatingBack.statusBarInset(context)
        }
    }
}
