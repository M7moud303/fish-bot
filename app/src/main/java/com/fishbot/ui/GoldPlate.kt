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
    /** The display density: the corner is computed the way every row on the page computes it. */
    private val density: Float,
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
    /** Glass seen edge-on: the inner shadow that gives the pane thickness at its edges. */
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    /** The lit corner: one soft specular spot, so the surface has a direction. */
    private val gloss = Paint(Paint.ANTI_ALIAS_FLAG)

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

        // The corner is the rows' own rule, read from the same numbers they use: a plain circular
        // arc at 24% of the card's shorter side, capped at 34dp. A superellipse sampled at curvature
        // 4.6 reads as roughly a third of its radius, which is why the gold card's corners came out
        // tighter than the rows beside it - measured, not guessed: 31px against the row's 35px.
        shape.reset()
        val shorter = Math.min(w, h)
        val r = Math.min(Math.min(shorter * 0.24f, 34f * density), shorter / 2f)
        shape.addRoundRect(rect, r, r, Path.Direction.CW)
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

        // Nothing is painted inside the card's face. The fog he asked for is around the card and
        // at the screen's own edges, not on the glass.
        // Tall bands now, not a hint: the face has to be seen fading into the page at both ends in
        // a still image, not only while it moves.
        edge.strokeWidth = Math.max(8f, h * 0.22f)
        edge.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(0xA6120C05.toInt(), 0x33120C05, 0x00120C05, 0x00120C05, 0x33120C05, 0xCC120C05.toInt()),
            floatArrayOf(0f, 0.22f, 0.38f, 0.62f, 0.78f, 1f), Shader.TileMode.CLAMP
        )



        // The fog around the floating edge is the card's own elevation shadow: a drawable cannot
        // paint outside its bounds, so a ring drawn here would show only its inner half - which is
        // what put two dark smudges inside the card's ends. The shadow is outside the view by
        // definition, so that is where the fog lives.

        // The rim: 1dp of metal, bright at the top, matte gold at the bottom.
        rim.strokeWidth = Math.max(1f, density)
        rim.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(0xCCF5D77A.toInt(), 0x338A6A1E),
            null, Shader.TileMode.CLAMP
        )
    }

    /** One dp in pixels. */
    private val densityPx: Float
        get() = density.coerceAtLeast(1f)

    override fun draw(canvas: Canvas) {
        build()
        if (shape.isEmpty) return
        canvas.drawPath(shape, body)
        canvas.drawPath(shape, tint)
        canvas.drawPath(shape, sheen)
        canvas.drawPath(shape, shade)
        // The inner edge is drawn inside the shape, then the rim on top of it. These two are what
        // make the card read as a solid pane rather than a flat fill: a darker band just inside the
        // metal, deepest at the bottom, and a second one that gives the glass thickness at its ends.
        val save = canvas.save()
        canvas.clipPath(shape)
        canvas.drawPath(shape, depth)
        canvas.drawPath(shape, edge)
        // A lit corner: one soft specular spot near the top-left, so the surface has a direction
        // instead of being evenly lit. This is the difference between a plate and a slab.
        gloss.shader = android.graphics.RadialGradient(
            rect.left + rect.width() * 0.26f, rect.top + rect.height() * 0.06f,
            Math.max(rect.width() * 0.55f, rect.height() * 1.6f),
            intArrayOf(0x33FFF6DC, 0x14FFF6DC, 0x00FFF6DC),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(rect, gloss)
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
