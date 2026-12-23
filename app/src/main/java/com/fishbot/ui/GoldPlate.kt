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
 * Luxury golden liquid glass, to his spec.
 *
 * Shape: a continuous squircle, curvature 4.6 - not a rounded rectangle, so the curve never breaks
 * into a straight edge and a corner.
 * Body: #CC14110A with a warm translucent gold laid over it, #26D4AF37, and a soft inner gradient
 * at the edges that reads as the thickness of the glass.
 * Rim: 1dp of metal, #B3F5D77A at the top fading to #338A6A1E at the bottom.
 * Sheen: one horizontal band of #26FFF3C4 at the top, gone by 35% of the height.
 * Nothing else: no glitter, no spots in the corners, no shine past that.
 */
class GoldPlate(
    private val radiusPx: Float,
    /** 1 is the solid body; less lets a blurred backdrop through underneath. */
    private val bodyAlpha: Float = 1f
) : Drawable() {

    companion object {
        /** His curvature, as the superellipse exponent the squircle is drawn from. */
        const val CURVATURE = 4.6f
    }

    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val depth = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private val rect = RectF()
    private val shape = Path()
    private var builtW = -1f
    private var builtH = -1f

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        super.onBoundsChange(bounds)
        rect.set(bounds)
        builtW = -1f
    }

    private fun build() {
        val w = rect.width()
        val h = rect.height()
        if (w <= 0f || h <= 0f) return
        if (w == builtW && h == builtH) return
        builtW = w
        builtH = h

        // A superellipse: |x/a|^n + |y/b|^n = 1 with n = 4.6 is the continuous squircle, sampled
        // finely enough that the curve has no visible facets at any size.
        shape.reset()
        val a = w / 2f
        val b = h / 2f
        val cx = rect.centerX()
        val cy = rect.centerY()
        val n = CURVATURE
        val steps = 360
        for (i in 0..steps) {
            val t = (i.toFloat() / steps) * 2f * Math.PI.toFloat()
            val ct = Math.cos(t.toDouble())
            val st = Math.sin(t.toDouble())
            val x = cx + a * Math.signum(ct).toFloat() * Math.pow(Math.abs(ct), 2.0 / n).toFloat()
            val y = cy + b * Math.signum(st).toFloat() * Math.pow(Math.abs(st), 2.0 / n).toFloat()
            if (i == 0) shape.moveTo(x, y) else shape.lineTo(x, y)
        }
        shape.close()

        // The body: near-black with a brown undertone, at the alpha his spec gives it.
        body.color = 0x14110A or (((0xCC * bodyAlpha).toInt().coerceIn(0, 255)) shl 24)

        // The warm gold in the glass: #26D4AF37, a tint rather than a colour.
        tint.color = 0x26D4AF37

        // One soft band of light across the top, gone by 35% of the height.
        sheen.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.top + h * 0.35f,
            intArrayOf(0x26FFF3C4, 0x00FFF3C4),
            null, Shader.TileMode.CLAMP
        )

        // Glass thickness: a soft inner edge, darker than the body, just inside the rim.
        depth.strokeWidth = Math.max(2f, h * 0.05f)
        depth.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(0x00000000, 0x33000000, 0x55000000),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP
        )

        // The rim: 1dp of metal, bright at the top, matte gold at the bottom.
        rim.strokeWidth = Math.max(1f, 1f * densityPx)
        rim.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(0xB3F5D77A.toInt(), 0x338A6A1E),
            null, Shader.TileMode.CLAMP
        )
    }

    /** One dp in this drawable's own pixels, from the bounds it is drawn at. */
    private val densityPx: Float
        get() = (rect.height() / 84f).coerceAtLeast(1f)

    override fun draw(canvas: Canvas) {
        build()
        if (shape.isEmpty) return
        canvas.drawPath(shape, body)
        canvas.drawPath(shape, tint)
        canvas.drawPath(shape, sheen)
        // The inner edge is drawn inside the shape, then the rim on top of it.
        val save = canvas.save()
        canvas.clipPath(shape)
        canvas.drawPath(shape, depth)
        canvas.restoreToCount(save)
        canvas.drawPath(shape, rim)
    }

    override fun setAlpha(alpha: Int) {
        body.alpha = alpha
        tint.alpha = alpha
        sheen.alpha = alpha
        rim.alpha = alpha
        depth.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        body.colorFilter = colorFilter
        tint.colorFilter = colorFilter
        sheen.colorFilter = colorFilter
        rim.colorFilter = colorFilter
        depth.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
