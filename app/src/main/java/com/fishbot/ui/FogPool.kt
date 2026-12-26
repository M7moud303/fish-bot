package com.fishbot.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View

/**
 * A soft pool of darkness, not a bar.
 *
 * The record control floats at the bottom of the events page, and a straight edge of fog behind it
 * would read as the bar he had just removed. This is a radial falloff centred under the control: it
 * is darkest where the pill sits and fades out in every direction, so there is no top edge to see,
 * only a pool the control stands in.
 */
class FogPool(context: Context, private val strength: Int = 0xE6000000.toInt()) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var builtForW = -1
    private var builtForH = -1

    init {
        isClickable = false
        isFocusable = false
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (builtForW != width || builtForH != height) build(w, h)
        canvas.drawRect(0f, 0f, w, h, paint)
    }

    private fun build(w: Float, h: Float) {
        builtForW = width
        builtForH = height
        // Centred on the pool's own width and sitting on its bottom edge, so the darkest point is
        // under the control and the falloff reaches the sides.
        paint.shader = RadialGradient(
            w / 2f, h * 0.92f, maxOf(w * 0.72f, h * 1.1f),
            intArrayOf(strength, strength and 0x00FFFFFF, 0x00000000),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
    }
}
