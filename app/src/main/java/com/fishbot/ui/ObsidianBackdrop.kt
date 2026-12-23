package com.fishbot.ui

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * The field the glass sits on: a deep navy vertical gradient, and nothing else. No glows, no halos,
 * no tint behind the glass - a card sits above the field by its border, not by lighting it.
 *
 * It is a static drawable: the one shader is built once per size and reused, so drawing costs a
 * single rectangle fill and allocates nothing.
 */
class ObsidianBackdrop : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var base: LinearGradient? = null
    private var builtFor = 0

    override fun onBoundsChange(bounds: Rect) {
        build(bounds)
    }

    private fun build(bounds: Rect) {
        val w = bounds.width().coerceAtLeast(1)
        val h = bounds.height().coerceAtLeast(1)
        val key = w * 31 + h
        if (builtFor == key) return
        builtFor = key
        base = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(TOP, MIDDLE, BOTTOM),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        build(b)
        paint.shader = base
        canvas.drawRect(b, paint)
        paint.shader = null
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Required by Drawable, and never used here.")
    override fun getOpacity(): Int = PixelFormat.OPAQUE

    private companion object {
        // The top is copied from the bottom: both edges land on the darkest tone, and the middle
        // lifts to #04060A so the page still has depth without either edge reading as a band. The
        // status bar area draws this same field behind it, so the strip at the top is not its own
        // colour either.
        const val TOP = 0xFF020306.toInt()
        const val MIDDLE = 0xFF04060A.toInt()
        const val BOTTOM = 0xFF020306.toInt()
    }
}
