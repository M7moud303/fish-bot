package com.fishbot.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Dark metal with gold light on it - not a gold fill.
 *
 * A mid-tone gold fill reads as dirty paint, which is what he rejected. So the plate is dark: a
 * deep base that runs from #3A2A12 at the top through #7A5A24 in the middle to #2E2210 at the
 * bottom, one bright specular band across the upper third that falls off fast, a light rim on the
 * top edge and a dark one below. The gold is the light; the plate stays metal.
 *
 * Everything is built once per size and drawn with no allocation.
 */
class GoldPlate(private val radiusPx: Float) : Drawable() {

    private val base = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private val path = Path()
    private var builtForHeight = -1f
    private var builtForWidth = -1f

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        super.onBoundsChange(bounds)
        rect.set(bounds)
    }

    private fun build() {
        val w = rect.width()
        val h = rect.height()
        if (w <= 0f || h <= 0f) return
        if (w == builtForWidth && h == builtForHeight) return
        builtForWidth = w
        builtForHeight = h

        path.reset()
        path.addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW)

        // The plate: deep at both ends, warm in the middle.
        base.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(0xFF3A2A12.toInt(), 0xFF7A5A24.toInt(), 0xFF2E2210.toInt()),
            floatArrayOf(0f, 0.46f, 1f),
            Shader.TileMode.CLAMP
        )

        // The light: one band across the upper third, peak at 35% of its own height, gone by 45% of
        // the plate. It is the only bright thing on the card.
        val bandBottom = rect.top + h * 0.45f
        sheen.shader = LinearGradient(
            rect.left, rect.top, rect.left, bandBottom,
            intArrayOf(0x00F0D79A, 0xE6F0D79A.toInt(), 0x00F0D79A),
            floatArrayOf(0f, 0.35f, 1f),
            Shader.TileMode.CLAMP
        )

        // The edge: bright on the top, dark at the bottom, so the plate reads as a solid object.
        rim.strokeWidth = Math.max(1f, h * 0.012f)
        rim.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(0xE6FFF3D0.toInt(), 0x66FFF3D0, 0x99000000.toInt()),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        build()
        if (path.isEmpty) return
        canvas.drawPath(path, base)
        val save = canvas.save()
        canvas.clipPath(path)
        canvas.drawRect(rect.left, rect.top, rect.right, rect.top + rect.height() * 0.45f, sheen)
        canvas.restoreToCount(save)
        canvas.drawPath(path, rim)
    }

    override fun setAlpha(alpha: Int) {
        base.alpha = alpha
        sheen.alpha = alpha
        rim.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        base.colorFilter = colorFilter
        sheen.colorFilter = colorFilter
        rim.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
