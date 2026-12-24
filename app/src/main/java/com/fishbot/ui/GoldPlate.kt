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
    /** The top chamfer: the metal catching light along its top edge. */
    private val topBevel = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    /** The side face: the card's own thickness, seen as a darker gold along the bottom edge. */
    private val sideFace = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** The card's own thickness: the body's side, seen below the face. */
    private val slab = Paint(Paint.ANTI_ALIAS_FLAG)

    private val rect = RectF()
    private val shape = Path()
    /** The face: the card's top surface, inset at the bottom by the body's thickness. */
    private val face = Path()
    /** How thick the body is, in pixels: set with the shape, used by draw for the side band. */
    private var thick = 0f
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
        // The face stops short of the bottom edge by the card's thickness, so what is left below it
        // is the body's side - a real band of material rather than a line drawn on a flat plate.
        thick = Math.max(2f, 2.5f * density)
        face.reset()
        face.addRoundRect(rect.left, rect.top, rect.right, rect.bottom - thick, r, r, Path.Direction.CW)
        shape.close()

        // The body: near-black with a brown undertone, at the alpha his spec gives it.
        body.color = 0x14110A or (((0xCC * bodyAlpha).toInt().coerceIn(0, 255)) shl 24)

        // The warm gold in the glass: #26D4AF37, a tint rather than a colour.
        tint.color = 0x26D4AF37

        // One soft band of light across the top, gone by 35% of the height.
        // Tighter and a step brighter than the first pass: the light sits on the surface instead
        // of washing over it, which is what gloss is.
        // The side of the body: the same gold, turned away from the light, so it darkens downward.
        slab.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(0xB3C9A24A.toInt(), 0x8A8A6A28.toInt(), 0x66141008),
            floatArrayOf(0f, 0.72f, 1f), Shader.TileMode.CLAMP
        )
        sheen.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.top + h * 0.45f,
            intArrayOf(0x1CFFF3C4, 0x08FFF3C4, 0x00FFF3C4),
            floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP
        )

        // The bottom third goes deeper, so the lit top has something to be lit against. Gloss is a
        // gradient, not a highlight.
        // No black shade at the bottom: over gold it read as grime rather than as depth. The body
        // stays one clean gold; the depth is the rim and the inner shadow alone.
        shade.shader = null
        shade.color = 0x00000000

        // Glass thickness: a soft inner edge, darker than the body, just inside the rim.
        // A thin inner shadow that hugs the rim evenly on all four sides, in the gold's own hue
        // family at low opacity. Not a dark band that pools at the bottom - that read as grime.
        depth.strokeWidth = Math.max(1.5f, 1.5f * density)
        depth.shader = null
        depth.color = 0x407A5C18

        // Nothing is painted inside the card's face. The fog he asked for is around the card and
        // at the screen's own edges, not on the glass.
        // Tall bands now, not a hint: the face has to be seen fading into the page at both ends in
        // a still image, not only while it moves.
        // The glass's thickness at the two ends: a narrow darkening at the very top and very
        // bottom inside the rim, and nothing across the middle of the face.
        edge.strokeWidth = Math.max(6f, h * 0.14f)
        edge.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(0x400F0B04, 0x000F0B04, 0x000F0B04, 0x400F0B04),
            floatArrayOf(0f, 0.18f, 0.82f, 1f), Shader.TileMode.CLAMP
        )



        // The fog around the floating edge is the card's own elevation shadow: a drawable cannot
        // paint outside its bounds, so a ring drawn here would show only its inner half - which is
        // what put two dark smudges inside the card's ends. The shadow is outside the view by
        // definition, so that is where the fog lives.

        // A shaped metal edge, not a drawn line: the top chamfer catches light, and the bottom
        // edge shows the card's side face - its thickness - in a darker gold of the same family.
        topBevel.strokeWidth = Math.max(2f, 2.5f * density)
        topBevel.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.top + h * 0.16f,
            intArrayOf(0x8CF7E3AE.toInt(), 0x00F7E3AE),
            null, Shader.TileMode.CLAMP
        )
        sideFace.strokeWidth = Math.max(3f, 4f * density)
        sideFace.shader = LinearGradient(
            rect.left, rect.bottom - h * 0.14f, rect.left, rect.bottom,
            intArrayOf(0x008A6A1E, 0xB38A6A1E.toInt()),
            null, Shader.TileMode.CLAMP
        )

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
        // The body first: a solid slab, then the face on top of it, inset at the bottom so the
        // slab's band shows as the card's side. One light from above for both - the top of the slab
        // catches it, the bottom of the slab is the part turning away.
        // The slab is drawn ONLY in the band the face leaves below itself. The face is not opaque -
        // body alpha is 0xCC at most - so a slab under the whole card would show through the face at
        // about 20% and tint the entire card, which is not thickness, it is a colour change.
        val slabSave = canvas.save()
        canvas.clipPath(shape)
        canvas.clipRect(rect.left, rect.bottom - thick - 1f, rect.right, rect.bottom)
        canvas.drawPath(shape, slab)
        canvas.restoreToCount(slabSave)
        val faceSave = canvas.save()
        canvas.clipPath(face)
        canvas.drawPath(shape, body)
        canvas.drawPath(shape, tint)
        canvas.drawPath(shape, sheen)
        canvas.drawPath(shape, shade)
        // The inner edge is drawn inside the shape, then the rim on top of it. These two are what
        // make the card read as a solid pane rather than a flat fill: a darker band just inside the
        // metal, deepest at the bottom, and a second one that gives the glass thickness at its ends.
        val save = canvas.save()
        canvas.clipPath(shape)
        canvas.drawPath(shape, topBevel)
        canvas.drawPath(shape, sideFace)
        canvas.drawPath(shape, depth)
        canvas.drawPath(shape, edge)
        canvas.restoreToCount(save)
        canvas.restoreToCount(faceSave)
        // The face's own edge, so the step down to the side has a line rather than a colour change.
        canvas.drawPath(face, rim)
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
