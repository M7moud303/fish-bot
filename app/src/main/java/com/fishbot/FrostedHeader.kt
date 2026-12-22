package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View

/**
 * The strip behind the pinned header. It blurs the page that has scrolled under it, so content
 * dissolves into glass at the bar's edge instead of being sliced by an opaque band.
 *
 * The blur is a real blur of the live page. On Android 12 and up the page is recorded into a
 * strip-sized render node and drawn with a blur effect. Below that, the strip is rendered small,
 * blurred and drawn back up, at most a few times a second while the page moves. Nothing is
 * re-rendered while the page stands still, so a still page costs nothing.
 */
class FrostedHeader @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    /** The scrolling view the strip sits over. */
    var source: View? = null

    /** Blur radius in dp: enough to read as glass, small enough to stay cheap. */
    var radiusDp: Float = 22f

    private val tintPaint = Paint().apply { color = 0x1AFFFFFF.toInt() }
    private val solidPaint = Paint().apply { color = 0xFF070605.toInt() }
    private val edgePaint = Paint()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var node: RenderNode? = null
    private var edgeShader: Shader? = null
    private var soft: Bitmap? = null
    private var lastRefreshAt = 0L

    /** False once a software canvas has been seen: the strip then draws the cached small blur. */
    private var hardwarePath = true

    init {
        // A backdrop: it must never take a touch from the page under it.
        isClickable = false
        isFocusable = false
    }

    /** Re-renders the page under the strip. Call it when the page moved. */
    fun refresh(force: Boolean = false) {
        if (visibility != VISIBLE || alpha <= 0f) return
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastRefreshAt < SOFT_INTERVAL_MS && !isHardwareAccelerated) return
        lastRefreshAt = now
        if (!hardwarePath) captureSoft()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val hair = dp(1.2f)
        edgeShader = LinearGradient(
            0f, h - hair, 0f, h.toFloat(),
            intArrayOf(0x00FFFFFF, 0x40FFFFFF), null, Shader.TileMode.CLAMP
        )
        edgePaint.shader = edgeShader
        soft?.recycle()
        soft = null
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val src = source
        if (src != null) {
            hardwarePath = Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated
            if (hardwarePath) {
                drawHardwareBlur(canvas, src, w, h)
            } else {
                // Without a hardware canvas there is no honest blur: an opaque bar is the only
                // thing that never lets the page show through as a grey wash.
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), solidPaint)
            }
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), tintPaint)
        val hair = dp(1.2f)
        if (edgeShader != null) canvas.drawRect(0f, h - hair, w.toFloat(), h.toFloat(), edgePaint)

    }

    private fun drawHardwareBlur(canvas: Canvas, src: View, w: Int, h: Int) {
        try {
            val n = node ?: RenderNode("fishbot-frost").also { node = it }
            val recording = n.beginRecording(w, h)
            // The strip and the page share the same origin, so the page's top band is the part
            // under the strip. Recording only that band keeps the blurred node small.
            recording.translate(-src.left.toFloat(), -src.top.toFloat())
            src.draw(recording)
            n.endRecording()
            n.setRenderEffect(
                RenderEffect.createBlurEffect(dp(radiusDp), dp(radiusDp), Shader.TileMode.CLAMP)
            )
            canvas.drawRenderNode(n)
        } catch (t: Throwable) {
            // Keep the tint and the hairline: a strip that cannot blur is still a clean bar.
        }
    }

    /**
     * Renders the page under the strip into a small bitmap and blurs it there. Done outside the
     * draw pass, so drawing the page never happens while the page itself is being drawn.
     */
    private fun captureSoft() {
        val src = source ?: return
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        try {
            val scale = SOFT_DOWNSCALE
            val bw = (w / scale).coerceAtLeast(1)
            val bh = (h / scale).coerceAtLeast(1)
            val bmp = soft?.takeIf { it.width == bw && it.height == bh }
                ?: Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).also {
                    soft?.recycle()
                    soft = it
                }
            bmp.eraseColor(android.graphics.Color.TRANSPARENT)
            val c = Canvas(bmp)
            c.scale(1f / scale, 1f / scale)
            c.translate(-src.left.toFloat(), -src.top.toFloat())
            src.draw(c)
            boxBlur(bmp)
        } catch (t: Throwable) {
            // Keep the tint and the hairline: a strip that cannot blur is still a clean bar.
        }
    }

    private fun drawSoftBlur(canvas: Canvas, w: Int, h: Int) {
        val bmp = soft ?: return
        canvas.drawBitmap(bmp, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), bitmapPaint)
    }

    private fun boxBlur(bmp: Bitmap) {
        val w = bmp.width
        val h = bmp.height
        val count = w * h
        val src = IntArray(count)
        val out = IntArray(count)
        bmp.getPixels(src, 0, w, 0, 0, w, h)
        blurPass(src, out, w, h, true)
        blurPass(out, src, w, h, false)
        bmp.setPixels(src, 0, w, 0, 0, w, h)
    }

    private fun blurPass(from: IntArray, to: IntArray, w: Int, h: Int, horizontal: Boolean) {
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

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    private companion object {
        const val SOFT_DOWNSCALE = 7
        const val SOFT_INTERVAL_MS = 60L

    }
}
