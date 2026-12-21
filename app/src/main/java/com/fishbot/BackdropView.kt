package com.fishbot

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * The field the glass sits on: a deep blue-black gradient, a few soft colour blooms and one state
 * halo centred on the capture pill.
 *
 * Cost: the whole field is painted once into a small bitmap (a quarter of the screen) and rebuilt
 * only when the size changes or the state fades. Drawing is then a single scaled bitmap blit, so
 * scrolling never pays for gradients, and nothing is blurred per frame.
 */
class BackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blit = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)

    private var cached: Bitmap? = null
    private var fieldCanvas: Canvas? = null
    private var lastRebuildAt = 0L
    private var centerX = Float.NaN
    private var centerY = Float.NaN

    private var tint: Int = IDLE_TINT
    private var animator: ValueAnimator? = null

    /** One of [IDLE], [CAPTURING] or [PAUSED]. Setting the same value twice does nothing. */
    var state: Int = IDLE
        set(value) {
            if (field == value) return
            field = value
            fadeTo(
                when (value) {
                    CAPTURING -> CAPTURE_TINT
                    PAUSED -> PAUSED_TINT
                    else -> IDLE_TINT
                }
            )
        }

    /** Blend state changes without a flash, then repaint the one centred halo. */
    private fun fadeTo(target: Int) {
        animator?.cancel()
        val from = tint
        if (width == 0 || height == 0) {
            tint = target
            return
        }
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 650L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                tint = mix(from, target, anim.animatedValue as Float)
                // The fade is a few repaints of a quarter-size bitmap, never a per-frame effect.
                val now = android.os.SystemClock.uptimeMillis()
                if (now - lastRebuildAt >= 50L) {
                    lastRebuildAt = now
                    rebuild()
                }
            }
        }.also { it.start() }
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        val inv = 1f - t
        return Color.argb(
            (Color.alpha(a) * inv + Color.alpha(b) * t).toInt(),
            (Color.red(a) * inv + Color.red(b) * t).toInt(),
            (Color.green(a) * inv + Color.green(b) * t).toInt(),
            (Color.blue(a) * inv + Color.blue(b) * t).toInt()
        )
    }

    fun setGlowCenter(x: Float, y: Float) {
        if (x == centerX && y == centerY) return
        centerX = x
        centerY = y
        rebuild()
    }

    private fun rebuild() {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val density = resources.displayMetrics.density
        val scale = 0.25f
        val bw = (w * scale).toInt().coerceAtLeast(1)
        val bh = (h * scale).toInt().coerceAtLeast(1)

        var bitmap = cached
        var canvas = fieldCanvas
        if (bitmap == null || bitmap.width != bw || bitmap.height != bh || canvas == null) {
            bitmap?.recycle()
            bitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            canvas = Canvas(bitmap)
            cached = bitmap
            fieldCanvas = canvas
        } else {
            canvas.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR)
        }
        canvas.save()
        canvas.scale(bw / w.toFloat(), bh / h.toFloat())

        paint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(0xFF0B1119.toInt(), 0xFF080C14.toInt(), 0xFF05080E.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        paint.shader = RadialGradient(
            w * 0.84f, h * 0.04f, 440f * density,
            intArrayOf(0x334C8DFF, 0x0F4C8DFF, 0x004C8DFF),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        paint.shader = RadialGradient(
            w * 0.08f, h * 0.5f, 400f * density,
            intArrayOf(0x266C6BFF, 0x0C6C6BFF, 0x006C6BFF),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        paint.shader = RadialGradient(
            w * 0.6f, h.toFloat(), 380f * density,
            intArrayOf(0x1F3FD0C9, 0x0A3FD0C9, 0x003FD0C9),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        val cx = if (centerX.isNaN()) w / 2f else centerX
        val cy = if (centerY.isNaN()) 150f * density else centerY
        val middle = Color.argb(
            (Color.alpha(tint) * 0.6f).toInt(),
            Color.red(tint), Color.green(tint), Color.blue(tint)
        )
        paint.shader = RadialGradient(
            cx, cy, 210f * density,
            intArrayOf(tint, middle, Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null
        canvas.restore()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuild()
    }

    override fun onDraw(canvas: Canvas) {
        val bitmap = cached ?: return
        canvas.drawBitmap(bitmap, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), blit)
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        fieldCanvas = null
        cached?.recycle()
        cached = null
        super.onDetachedFromWindow()
    }

    companion object {
        const val IDLE = 0
        const val CAPTURING = 1
        const val PAUSED = 2

        // Low alpha on purpose: a hint of light around the pill, never a colour wash.
        private val IDLE_TINT = Color.argb(0x30, 0x6C, 0x8D, 0xFF)
        private val CAPTURE_TINT = Color.argb(0x38, 0x3F, 0xD0, 0xC9)
        private val PAUSED_TINT = Color.argb(0x38, 0x9C, 0x9B, 0xFF)
    }
}
