package com.fishbot.ui

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*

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

        // The page is pure black; the only light on it is the faint halo around the pill.
        paint.color = 0xFF000000.toInt()
        paint.shader = null
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        val cx = if (centerX.isNaN()) w / 2f else centerX
        val cy = if (centerY.isNaN()) 150f * density else centerY
        val middle = Color.argb(
            (Color.alpha(tint) * 0.6f).toInt(),
            Color.red(tint), Color.green(tint), Color.blue(tint)
        )
        paint.shader = RadialGradient(
            cx, cy, 260f * density,
            intArrayOf(tint, middle, Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        // Two deep blooms, the only light behind the cards. They are what the glass has to show
        // when it sits over this field: without them a card on black is a card on nothing.
        paint.shader = RadialGradient(
            w * 0.82f, h * 0.16f, 300f * density,
            intArrayOf(BLOOM_COOL, Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = RadialGradient(
            w * 0.12f, h * 0.62f, 260f * density,
            intArrayOf(BLOOM_WARM, Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null
        canvas.restore()

        // The field is blurred once, here, at the spec's radius scaled into this small bitmap:
        // 28dp on screen is 7px at quarter size. Baked, so the page pays nothing per frame.
        boxBlur(bitmap, (BLUR_DP * density * scale / 2f).toInt().coerceAtLeast(1))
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

    /** Three box passes: a real Gaussian-looking blur, done once at build time. */
    private fun boxBlur(bitmap: Bitmap, radius: Int) {
        if (radius < 1) return
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val temp = IntArray(pixels.size)
        repeat(3) {
            blurPass(pixels, temp, w, h, radius, horizontal = true)
            blurPass(temp, pixels, w, h, radius, horizontal = false)
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun blurPass(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int, horizontal: Boolean) {
        val span = radius * 2 + 1
        for (y in 0 until h) {
            for (x in 0 until w) {
                var a = 0; var r = 0; var g = 0; var b = 0; var n = 0
                for (k in -radius..radius) {
                    val sx = if (horizontal) x + k else x
                    val sy = if (horizontal) y else y + k
                    if (sx < 0 || sy < 0 || sx >= w || sy >= h) continue
                    val c = src[sy * w + sx]
                    a += c ushr 24 and 0xFF
                    r += c ushr 16 and 0xFF
                    g += c ushr 8 and 0xFF
                    b += c and 0xFF
                    n++
                }
                dst[y * w + x] = if (n == 0) src[y * w + x] else
                    ((a / n) shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
    }

    companion object {
        /** The spec's blur radius on the page's own field, in dp. */
        const val BLUR_DP = 28f
        /** Deep, barely there: a cool bloom upper right and a warm one lower left. */
        private val BLOOM_COOL = Color.argb(0x16, 0x6C, 0x8D, 0xFF)
        private val BLOOM_WARM = Color.argb(0x0C, 0xD4, 0xAF, 0x37)
        const val IDLE = 0
        const val CAPTURING = 1
        const val PAUSED = 2

        // Low alpha on purpose: a hint of light around the pill, never a colour wash.
        private val IDLE_TINT = Color.argb(0x14, 0x6C, 0x8D, 0xFF)
        private val CAPTURE_TINT = Color.argb(0x1C, 0x3F, 0xD0, 0xC9)
        private val PAUSED_TINT = Color.argb(0x1C, 0x9C, 0x9B, 0xFF)
    }
}
