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
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * The field the glass sits on: a deep navy vertical gradient with two faint glows, cyan near the
 * top right and emerald near the bottom left.
 *
 * It is a static drawable. The three shaders are built once per size and reused, so drawing costs
 * three rectangle fills and allocates nothing; nothing is blurred and nothing is recalculated on
 * scroll. The glows stay under about twelve percent so the glass, the hairlines and every line of
 * text keep the contrast they have on a flat black field.
 */
class ObsidianBackdrop : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var base: LinearGradient? = null
    private var glowCyan: RadialGradient? = null
    private var glowEmerald: RadialGradient? = null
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
        glowCyan = RadialGradient(
            w * 0.85f, h * 0.12f, w * 0.72f,
            intArrayOf(CYAN_GLOW, Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        glowEmerald = RadialGradient(
            w * 0.12f, h * 0.78f, w * 0.75f,
            intArrayOf(EMERALD_GLOW, Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        build(b)
        paint.shader = base
        canvas.drawRect(b, paint)
        paint.shader = glowCyan
        canvas.drawRect(b, paint)
        paint.shader = glowEmerald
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
        const val TOP = 0xFF080C14.toInt()
        const val MIDDLE = 0xFF04060A.toInt()
        const val BOTTOM = 0xFF020306.toInt()
        const val CYAN_GLOW = 0x1E22D3EE
        const val EMERALD_GLOW = 0x1810B981
    }
}
