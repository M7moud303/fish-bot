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
    }
}
