package com.fishbot.ui

import android.content.Context
import android.graphics.Canvas
import android.view.View

/**
 * The 5-layer glass as a view, so a control can wear the same material as the bubble.
 *
 * It draws nothing else: no tint of its own, no border of its own. The body, the refraction rim and
 * the specular light all come from [GlassBody], which is the one place they are defined.
 */
class GlassView @JvmOverloads constructor(
    context: Context,
    private val radiusDp: Float = 20f,
    private val tintAlpha: Int = 24
) : View(context) {

    private var lightX = GlassBody.REST_X
    private var lightY = GlassBody.REST_Y

    fun lightAt(x: Float, y: Float) {
        val w = width.coerceAtLeast(1).toFloat()
        val h = height.coerceAtLeast(1).toFloat()
        lightX = (x / w).coerceIn(0.05f, 0.95f)
        lightY = (y / h).coerceIn(0.05f, 0.95f)
        invalidate()
    }

    fun lightRest() {
        if (lightX == GlassBody.REST_X && lightY == GlassBody.REST_Y) return
        lightX = GlassBody.REST_X
        lightY = GlassBody.REST_Y
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        GlassBody.draw(canvas, w, h, radiusDp * resources.displayMetrics.density, lightX, lightY, tintAlpha)
    }
}
