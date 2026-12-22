package com.fishbot

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View

/**
 * The strip behind the pinned header. It blurs the page that has scrolled under it, so content
 * dissolves into glass at the bar's edge instead of being sliced by an opaque band.
 *
 * The blur is a real blur of the live page: [source] is recorded into a render node the size of
 * the strip and that node is drawn with a blur effect. Nothing is re-recorded while the page
 * stands still, so a still page costs nothing; while it moves, only the strip-sized node is
 * redrawn. A device that cannot do it keeps the tint and the hairline, never a crash.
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
    private val edgePaint = Paint()
    private var node: RenderNode? = null
    private var edgeShader: Shader? = null

    init {
        // A backdrop: it must never take a touch from the page under it.
        isClickable = false
        isFocusable = false
    }

    /** Re-records the page under the strip. Call it when the page moved. */
    fun refresh() {
        if (visibility == VISIBLE && alpha > 0f) invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val hair = dp(1.2f)
        edgeShader = LinearGradient(
            0f, h - hair, 0f, h.toFloat(),
            intArrayOf(0x00FFFFFF, 0x40FFFFFF), null, Shader.TileMode.CLAMP
        )
        edgePaint.shader = edgeShader
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        drawBlurredSource(canvas, w, h)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), tintPaint)
        val hair = dp(1.2f)
        if (edgeShader != null) canvas.drawRect(0f, h - hair, w.toFloat(), h.toFloat(), edgePaint)
    }

    private fun drawBlurredSource(canvas: Canvas, w: Int, h: Int) {
        val src = source ?: return
        if (Build.VERSION.SDK_INT < 31 || !isHardwareAccelerated) return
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
            // Keep the tint and the hairline: a frosted strip that cannot blur is still a clean bar.
        }
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
