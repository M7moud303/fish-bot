package com.fishbot

import android.content.Context
import android.graphics.Canvas
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View

/**
 * The top region of the page: whatever scrolls under it is blurred where it passes, and nothing
 * else is drawn. There is no fill, no tint, no edge line and no bar, so the page stays black and
 * no surface can ever stack up. 303 and the capture pill are drawn above this, sharp.
 *
 * On Android 12 and up this is a real blur of the live page through a render node. Below 12 the
 * region draws nothing at all: the content simply stays sharp, which is honest and still has no
 * grey bar to look at.
 */
class BlurRegion @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    /** The scrolling view whose top band this region blurs. */
    var source: View? = null

    /** Blur radius in dp. */
    var radiusDp: Float = 24f

    private var node: RenderNode? = null

    init {
        isClickable = false
        isFocusable = false
    }

    /** Re-renders the band. Call it when the page moved. */
    fun refresh() {
        if (visibility == VISIBLE && alpha > 0f) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val src = source ?: return
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        if (Build.VERSION.SDK_INT < 31 || !canvas.isHardwareAccelerated) return
        try {
            val n = node ?: RenderNode("fishbot-blur").also { node = it }
            val recording = n.beginRecording(w, h)
            // The region and the page share the same origin, so the page's top band is exactly the
            // part under this region. Recording only that band keeps the blurred node small.
            recording.translate(-src.left.toFloat(), -src.top.toFloat())
            src.draw(recording)
            n.endRecording()
            n.setRenderEffect(
                RenderEffect.createBlurEffect(dp(radiusDp), dp(radiusDp), Shader.TileMode.CLAMP)
            )
            canvas.drawRenderNode(n)
        } catch (t: Throwable) {
            // A device that refuses the render node simply keeps sharp content: no bar, no grey.
        }
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
