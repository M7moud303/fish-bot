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
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val depth = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    /** The fog the floating card sits in: a wide, soft, dark ring under the rim. */
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    /** Glass seen edge-on: the inner shadow that gives the pane thickness at its edges. */
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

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

        // His curvature, on the established geometry: the card keeps the box it has always had -
        // full width, the row height, the same radius - and only the corners are drawn as a
        // continuous squircle instead of a circular arc. A superellipse stretched over the whole
        // card would turn it into a pill, which is a different card, not a different corner.
        shape.reset()
        val r = Math.min(radiusPx, Math.min(w, h) / 2f)
        val n = CURVATURE
        fun corner(cx: Float, cy: Float, from: Float, to: Float) {
            val steps = 24
            for (i in 0..steps) {
                val t = from + (to - from) * (i.toFloat() / steps)
                val ct = Math.cos(t.toDouble())
                val st = Math.sin(t.toDouble())
                val x = cx + r * Math.signum(ct).toFloat() * Math.pow(Math.abs(ct), 2.0 / n).toFloat()
                val y = cy + r * Math.signum(st).toFloat() * Math.pow(Math.abs(st), 2.0 / n).toFloat()
                if (shape.isEmpty) shape.moveTo(x, y) else shape.lineTo(x, y)
            }
        }
        val l = rect.left
        val t0 = rect.top
        val rr = rect.right
        val bt = rect.bottom
        val half = Math.PI.toFloat() / 2f
        // Top-left, then clockwise: the squircle corner is the quarter superellipse at each corner.
        corner(l + r, t0 + r, Math.PI.toFloat(), Math.PI.toFloat() + half)
        corner(rr - r, t0 + r, Math.PI.toFloat() + half, Math.PI.toFloat() * 2f)
        corner(rr - r, bt - r, 0f, half)
        corner(l + r, bt - r, half, Math.PI.toFloat())
        shape.close()

        // The body: near-black with a brown undertone, at the alpha his spec gives it.
        body.color = 0x14110A or (((0xCC * bodyAlpha).toInt().coerceIn(0, 255)) shl 24)

        // The warm gold in the glass: #26D4AF37, a tint rather than a colour.
        tint.color = 0x26D4AF37

        // One soft band of light across the top, gone by 35% of the height.
        // Tighter and a step brighter than the first pass: the light sits on the surface instead
        // of washing over it, which is what gloss is.
        sheen.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.top + h * 0.35f,
            intArrayOf(0x40FFF3C4, 0x0FFFF3C4, 0x00FFF3C4),
            floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP
        )

        // The bottom third goes deeper, so the lit top has something to be lit against. Gloss is a
        // gradient, not a highlight.
        shade.shader = LinearGradient(
            rect.left, rect.top + h * 0.55f, rect.left, rect.bottom,
            intArrayOf(0x00000000, 0x3D000000),
            null, Shader.TileMode.CLAMP
        )

        // Glass thickness: a soft inner edge, darker than the body, just inside the rim.
        depth.strokeWidth = Math.max(2f, h * 0.05f)
        depth.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(0x00000000, 0x33000000, 0x55000000),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP
        )

        // Glass seen edge-on. The top and bottom edges are where a pane shows its thickness: a
        // short inner shadow just inside the outline, in the card's own dark, never black.
        edge.strokeWidth = Math.max(3f, h * 0.09f)
        edge.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(0x66120C05, 0x00120C05, 0x00120C05, 0x80120C05.toInt()),
            floatArrayOf(0f, 0.18f, 0.72f, 1f), Shader.TileMode.CLAMP
        )

        // The fog the card floats in: a wide soft dark ring. Its inner half is covered by the body
        // drawn after it, so what shows is only the part just outside the card, dying out.
        halo.strokeWidth = Math.max(6f, h * 0.16f)
        halo.color = 0xCC05050A.toInt()
        halo.maskFilter = android.graphics.BlurMaskFilter(
            Math.max(4f, h * 0.10f), android.graphics.BlurMaskFilter.Blur.NORMAL
        )

        // The rim: 1dp of metal, bright at the top, matte gold at the bottom.
        rim.strokeWidth = Math.max(1f, 1f * densityPx)
        rim.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(0xCCF5D77A.toInt(), 0x338A6A1E),
            null, Shader.TileMode.CLAMP
        )
    }

    /** One dp in this drawable's own pixels, from the bounds it is drawn at. */
    private val densityPx: Float
        get() = (rect.height() / 84f).coerceAtLeast(1f)

    override fun draw(canvas: Canvas) {
        build()
        if (shape.isEmpty) return
        canvas.drawPath(shape, halo)
        canvas.drawPath(shape, body)
        canvas.drawPath(shape, tint)
        canvas.drawPath(shape, sheen)
        canvas.drawPath(shape, shade)
        // The inner edge is drawn inside the shape, then the rim on top of it.
        val save = canvas.save()
        canvas.clipPath(shape)
        canvas.drawPath(shape, depth)
        canvas.drawPath(shape, edge)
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
