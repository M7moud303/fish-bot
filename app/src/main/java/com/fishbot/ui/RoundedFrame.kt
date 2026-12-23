package com.fishbot.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.util.AttributeSet
import android.widget.FrameLayout

/**
 * A frame that clips its children to a rounded rectangle.
 *
 * Outline clipping alone is not enough: a tile that carries a picture draws the picture square and
 * the corner never appears. This clips the canvas, so the corner is real in any renderer.
 */
class RoundedFrame @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    /** The corner radius in pixels. The gallery sets it to the same 28dp as every card. */
    var radiusPx: Float = 28f * resources.displayMetrics.density
        set(value) {
            field = value
            invalidate()
        }

    private val clip = Path()
    private val rim = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 1f * resources.displayMetrics.density
        shader = android.graphics.LinearGradient(
            0f, 0f, 0f, 1f,
            intArrayOf(0x2EFFFFFF, 0x0DFFFFFF),
            floatArrayOf(0f, 1f),
            android.graphics.Shader.TileMode.CLAMP
        )
    }

    override fun dispatchDraw(canvas: Canvas) {
        val r = radiusPx
        if (r <= 0f) {
            super.dispatchDraw(canvas)
            return
        }
        val save = canvas.save()
        clip.reset()
        clip.addRoundRect(
            0f, 0f, width.toFloat(), height.toFloat(), r, r, Path.Direction.CW
        )
        canvas.clipPath(clip)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(save)
        // The same hairline as every card, drawn over the picture so the tile reads as a card.
        rim.shader?.setLocalMatrix(android.graphics.Matrix().apply {
            setScale(1f, height.toFloat().coerceAtLeast(1f), 0f, 0f)
        })
        canvas.drawRoundRect(
            rim.strokeWidth / 2f, rim.strokeWidth / 2f,
            width - rim.strokeWidth / 2f, height - rim.strokeWidth / 2f,
            r, r, rim
        )
    }
}
