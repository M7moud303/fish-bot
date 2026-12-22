package com.fishbot

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View

/**
 * The run pill's surface: the content behind the pill, blurred through it, clipped to the pill's
 * own rounded shape. One shape, one surface, one label, and the thinnest hairline only so the pill
 * can still be found on black, where a blur of black is black.
 *
 * Below Android 12 there is no honest blur, so the surface is one flat dark grey instead: still one
 * shape, still no gradient, no ring and no shadow.
 */
class FrostedFill(
    private val target: View,
    private val source: View,
    private val radiusPx: Float
) : Drawable() {

    private val hairline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = 0x1FFFFFFF
    }
    private val flat = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1A1A1A.toInt() }
    private val path = Path()
    private val rect = RectF()
    private val targetAt = IntArray(2)
    private val sourceAt = IntArray(2)
    private var node: RenderNode? = null

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        rect.set(b)
        path.reset()
        path.addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW)
        if (Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated) {
            try {
                target.getLocationInWindow(targetAt)
                source.getLocationInWindow(sourceAt)
                val dx = (targetAt[0] - sourceAt[0]).toFloat()
                val dy = (targetAt[1] - sourceAt[1]).toFloat()
                val n = node ?: RenderNode("fish-pill").also { node = it }
                val recording = n.beginRecording(b.width(), b.height())
                recording.translate(-dx, -dy)
                source.draw(recording)
                n.endRecording()
                n.setRenderEffect(
                    RenderEffect.createBlurEffect(
                        radiusPx * 0.75f, radiusPx * 0.75f, Shader.TileMode.CLAMP
                    )
                )
                canvas.save()
                canvas.clipPath(path)
                canvas.drawRenderNode(n)
                canvas.restore()
            } catch (t: Throwable) {
                canvas.drawPath(path, flat)
            }
        } else {
            canvas.drawPath(path, flat)
        }
        canvas.drawPath(path, hairline)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
