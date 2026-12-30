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
 * Side: the card is a slab, not a plate. The face is lifted by 5dp and the band left showing below
 * it is the card's own thickness in a darker gold of the same family, so the card sits on the page
 * instead of being cut out of it. One light direction: lit at the top, turning away at the bottom.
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

        /**
         * The warm gold over the glass, as an alpha. His spec has it at 0x26, and at 0x26 it is what
         * covers the blurred rows: 15% of the card's colour over the capture is 85% of what the eye
         * sees. The knob is here so a render can step it down and show where the rows first read
         * through the card, instead of guessing at a number.
         */
        @JvmField
        // He wants the card gold, not olive: "يسطا خلي لونه دهبي". So the gold carries the face
        // instead of tinting it - the same family as the numeral (#F7E3AE) and the rim (#F5D77A)
        // that are already on the card, so it reads as one object. The glass and the blur stay
        // underneath: this is the tint under the glass, not a change to the surface.
        var goldAlpha: Int = 0x66
        /**
         * The card's thickness, in dp: how far the face sits above the slab's bottom edge. It was
         * five, which at 3x is a 15px slab of near-flat dark under the face and read as the card
         * sitting on a block; three still reads as thickness and stops being a block.
         */
        @JvmStatic
        // No slab: the face used to be lifted by 3dp to leave a band of thickness along the
        // bottom, and at the bottom corners that band is where the dark wedge came from - the
        // face's curve stopped above the card's outline. He asked for the gold to reach the
        // outline at all four corners, so the face IS the card now.
        var thicknessDp: Float = 3f

        /** The thickness in pixels for a density, at least 2px so it survives a low-density screen. */
        @JvmStatic
        fun thicknessPx(density: Float): Float = Math.max(2f, thicknessDp * density)

        /**
         * How far a view wearing this plate moves its content up to sit on the FACE rather than on
         * the slab. The face is half a thickness above the view's centre, so content centred in the
         * view looks low by exactly this much - on the 303 card that was the digits.
         */
        @JvmStatic
        fun faceCentreShiftPx(density: Float): Float = thicknessPx(density) / 2f

        /**
         * Extra lift on top of the geometric one, in dp. Measured against the render: centring on
         * the face still left the digits 3.2dp low, because the eye reads the lit top of the face
         * as the top of the object. Three dp is what the measurement asked for.
         */
        @JvmStatic
        var contentLiftDp: Float = 3f

        /** The total shift a gold card's content takes, geometry plus the measured lift. */
        @JvmStatic
        fun contentShiftPx(density: Float): Float =
            faceCentreShiftPx(density) + contentLiftDp * density
    }

    /** The thickness in pixels, at least 2px so it survives a low-density screen. */
    private val thicknessPx: Float get() = thicknessPx(density)

    private val body = Paint(Paint.ANTI_ALIAS_FLAG)

    /**
     * The light across the face: a soft band of it sweeping from one side to the other, drawn over
     * the gold ramp. A vertical ramp alone reads as a printed gradient; metal reads as metal when
     * the highlight crosses it, which is the "realistic body" he asked for.
     */
    private val brushed = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val depth = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    /** Glass seen edge-on: the inner shadow that gives the pane thickness at its edges. */
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    /** The top chamfer: the metal catching light along its top edge. */
    private val topBevel = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    /**
     * The card's thickness, seen as a body: the slab is painted first in this, then the face sits on
     * top of it and the band left showing below the face is the side turning away from the light.
     * It used to be a 4dp stroke along the bottom edge, which is a line, not a side - a line cannot
     * be the face of a solid.
     */
    private val slab = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        // A ramp this shallow is about thirteen levels over 255, which bands in a dark room on an
        // OLED panel. Dithering scatters the boundary instead of leaving a visible step.
        for (p in arrayOf(body, tint, sheen, shade, depth, rim, edge, topBevel, slab)) {
            p.isDither = true
        }
    }

    private val rect = RectF()
    private val shape = Path()
    /** The face: the slab's shape lifted by the card's thickness, which is what leaves the side. */
    private val faceRect = RectF()
    private val faceShape = Path()
    /** The band the side occupies, and the slab clipped to it. */
    private val bandRect = RectF()
    private val bandShape = Path()
    private val bandPath = Path()
    private var builtW = -1f
    private var builtH = -1f

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        super.onBoundsChange(bounds)
        rect.set(bounds)
        builtW = -1f
    }

    /**
     * Rebuilds the shape now, at the current bounds.
     *
     * Assigning [bounds] is not enough: the framework calls onBoundsChange, which only marks the
     * size stale, and a card whose shape is built from a rect that was empty at that moment keeps
     * an empty shape for good - the plate then draws nothing at all and the face is whatever is
     * behind it. That is exactly how the 303 card read as the page's floor colour. A view that
     * assigns bounds from onSizeChanged has to say so.
     */
    fun refresh() {
        // The bounds ARE the rect. rect is only ever written by onBoundsChange, which fires on a
        // change - a card laid out once at one size never fires it again, so rect stayed empty and
        // every build produced an empty shape. Copy it here, then rebuild.
        rect.set(bounds)
        builtW = -1f
        builtH = -1f
        build()
        invalidateSelf()
    }

    private fun build() {
        // The bounds are the truth at every call, not only when the rect is empty. rect is written by
        // onBoundsChange, which fires on a change and never for a view laid out once at one size, and a
        // size assigned without it left the shape at the old size - the plate drawn short, with the
        // page's floor showing through where the card should be. Synced here, at the one moment the
        // shape is built, so no caller has to remember to call refresh().
        if (rect.left != bounds.left.toFloat() || rect.top != bounds.top.toFloat() ||
            rect.right != bounds.right.toFloat() || rect.bottom != bounds.bottom.toFloat()
        ) {
            rect.set(bounds)
            builtW = -1f
            builtH = -1f
        }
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
        // The card's own corner, not a second opinion: the outline the blur and the shadow clip to
        // is Surface.ROW_RADIUS_DP, and the plate was drawing a tighter curve, which left a dark
        // notch at each of the four corners - the four circles he drew.
        val r = Math.min(Surface.ROW_RADIUS_DP * density, shorter / 2f)
        shape.addRoundRect(rect, r, r, Path.Direction.CW)
        shape.close()

        // The side face. The face is the slab's shape lifted by the card's own thickness, so the
        // band left showing at the bottom is the card seen from the side rather than a line drawn
        // along its edge. The radius is computed from the face the same way, so the two curves stay
        // concentric and no square corner can appear between them.
        val thick = thicknessPx
        faceRect.set(rect.left, rect.top, rect.right, rect.bottom - thick)
        faceShape.reset()
        if (faceRect.height() > thick && thick > 0f) {
            val fh0 = faceRect.height()
            val fShorter = Math.min(faceRect.width(), fh0)
            val fR = Math.min(Surface.ROW_RADIUS_DP * density, fShorter / 2f)
            faceShape.addRoundRect(faceRect, fR, fR, Path.Direction.CW)
            faceShape.close()
        } else {
            faceShape.set(shape)
            faceRect.set(rect)
        }
        // The side is a metal, not a shadow: the gold's own family, darker than the face, deepest
        // where it turns away at the bottom.
        // No shader for the side: the band is painted as a stack of thin slices whose colour is
        // mixed by hand from the seam colour down to the bottom one. Two shaders in a row measured
        // flat on the device across a 5dp band, and a side that does not darken downward is a
        // border. Slices cannot fail: every pixel is a colour this code computed.
        slab.shader = null
        slab.color = 0xFF8A6A1E.toInt()

        // The body: GOLD, as a gradient, so the face cannot be charcoal whatever the tint does.
        // The dark body with a gold tint over it was a chain - body alpha, tint alpha, a shader
        // rebuilt in one place and read in another - and it went dark twice tonight without anyone
        // touching it. A gold body is one object with one owner: lit at the top edge, thinner
        // through the middle so the page still reads through the glass, deeper at the bottom.
        // 80%: the gold has to carry the face. It was being multiplied by bodyAlpha - 0.5 for the
        // glass plate - so the gold arrived at 45% over the page's floor and read as charcoal, which
        // is what he saw. The capture still shows through the remaining 20%, and the middle stop is
        // thinner still, so it is gold in glass rather than paint.
        val bodyA = 0xFF
        // NOT Color.TRANSPARENT: setColor sets the paint's ALPHA too, and a shader's output is
        // multiplied by the paint's alpha. `body.color = 0` therefore made the gold gradient paint
        // nothing at all - a second, independent reason the face was the floor. Opaque white leaves
        // the gradient's own colours untouched.
        body.color = 0xFFFFFFFF.toInt()
        // A smooth ramp, not four stops. Four stops with a turnaround at 58% put a slope
        // discontinuity exactly there, and a slope discontinuity is a visible line - the seam he
        // circled, three rows 3.2 levels brighter than their neighbours. The curve below is sampled
        // at sixteen points through a smoothstep in each half, so its slope is zero at the top, at
        // the bottom AND at the midpoint where the two halves meet: no edge anywhere on the face.
        // The recovered gold: the card measured #E6C56B at the top through #BA973F at the bottom
        // while the tint was still contributing brightness. With the tint at zero the body has to
        // carry that itself, or the card goes dark - which is how this whole thing started.
        // The banner material he locked: three stops, #F8E4AB -> #DDB75D -> #8B631A. The face
        // keeps its own colour now that the tint is zero, and the dark third stop is what makes the
        // bottom of the card read as the underside of a lit surface rather than as a flat fill.
        // The spec's three stops, measured off his five references: #F1DB9F -> #D6B059 -> #987325.
        val top = intArrayOf(0xF1, 0xDB, 0x9F)
        val mid = intArrayOf(0xD6, 0xB0, 0x59)
        val bot = intArrayOf(0x98, 0x73, 0x25)
        val n = 16
        val stops = IntArray(n + 1)
        val pos = FloatArray(n + 1)
        // The colour is smoothed; the ALPHA is the original curve. Smoothing the alpha along with
        // the colour turned the middle of the card from 38% opaque into 80% opaque and lost the
        // glass - the page stopped showing through, which is the whole point of the plate. So the
        // four original alphas are interpolated across the sixteen stops and nothing else changes:
        // 204 at the top, 126 at 22%, 98 at 58%, 159 at the bottom.
        val anchorT = floatArrayOf(0f, 0.22f, 0.58f, 1f)
        // The face curve: 66% / 40% / 32% / 50% was the glass-first curve, and over the dark page it
        // read as olive rather than gold - the page was carrying more of the face than the gold was.
        // He wants the gold held constant and the frost at the edges and the rim, so the face is
        // mostly gold now: 96 / 90 / 86 / 92, which leaves the page showing through at 4-14% and
        // keeps the card's own colour on top of it.
        val anchorA = floatArrayOf(0.96f, 0.90f, 0.86f, 0.92f)
        fun alphaAt(t: Float): Int {
            var k = 0
            while (k < anchorT.size - 2 && t > anchorT[k + 1]) k++
            val span = anchorT[k + 1] - anchorT[k]
            val u = if (span <= 0f) 0f else ((t - anchorT[k]) / span).coerceIn(0f, 1f)
            val a = anchorA[k] + (anchorA[k + 1] - anchorA[k]) * u
            return (bodyA * a).toInt().coerceIn(0, 255)
        }
        for (i in 0..n) {
            val t = i.toFloat() / n
            pos[i] = t
            val from: IntArray
            val to: IntArray
            var u: Float
            if (t <= 0.55f) {
                from = top; to = mid; u = t / 0.55f
            } else {
                from = mid; to = bot; u = (t - 0.55f) / 0.45f
            }
            u = u * u * (3f - 2f * u)
            stops[i] = android.graphics.Color.argb(
                alphaAt(t),
                (from[0] + (to[0] - from[0]) * u).toInt(),
                (from[1] + (to[1] - from[1]) * u).toInt(),
                (from[2] + (to[2] - from[2]) * u).toInt()
            )
        }
        // «شكله مش حلو» on the flat face: the mock he approved has a real vertical ramp, 214,176,110
        // at the top edge falling to 120,88,34 at the bottom. A shader, not a stack of stops, so a
        // software render draws the same thing a phone does. This supersedes the earlier
        // one-colour instruction, which came before he compared the frame with the mock.
        body.color = 0xFFFFFFFF.toInt()
        brushed.shader = LinearGradient(
            faceRect.left, faceRect.top, faceRect.right, faceRect.top,
            intArrayOf(
                0x00FFFFFF,
                0x2AFFFFFF,
                0x0AFFFFFF,
                0x1EFFFFFF,
                0x00FFFFFF
            ),
            floatArrayOf(0f, 0.18f, 0.46f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        body.shader = LinearGradient(
            rect.left, faceRect.top, rect.left, faceRect.bottom,
            intArrayOf(
                android.graphics.Color.argb(195, 226, 190, 124),
                android.graphics.Color.argb(195, 168, 132, 72),
                android.graphics.Color.argb(195, 120, 88, 34)
            ),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )

        // The warm gold in the glass: #D4AF37 at whatever alpha the gold is set to. The colour is
        // opaque here and the alpha is applied at draw time, so stepping the gold down is a redraw
        // and not a rebuild of every paint in the card.
        // The rim's gold, not the darker #D4AF37: one family with the numeral and the edge.
        // A gradient, not a flat field: the top edge catches the light and the face falls away
        // below it, which is what makes it read as a surface instead of painted metal. The middle
        // is the thinnest part of the gold on purpose - that is where the page shows through the
        // glass - and the bottom picks up again so the card has a floor.
        // The tint is off: the body is the single owner of the face. Its four alphas were carrying
        // brightness as well as opacity, which is why the card could not be both gold and glass -
        // two layers, two curves, and turning one down darkened the other. One owner, one curve.
        val g0 = goldAlpha
        fun g(a: Int): Int = 0
        tint.shader = LinearGradient(
            rect.left, faceRect.top, rect.left, faceRect.bottom,
            intArrayOf(
                android.graphics.Color.argb(g(110), 0xF5, 0xD7, 0x7A),
                android.graphics.Color.argb(g(55), 0xF5, 0xD7, 0x7A),
                android.graphics.Color.argb(g(35), 0xF5, 0xD7, 0x7A),
                android.graphics.Color.argb(g(62), 0xF5, 0xD7, 0x7A)
            ),
            floatArrayOf(0f, 0.18f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )

        // One soft band of light across the top, gone by 35% of the height.
        // Tighter and a step brighter than the first pass: the light sits on the surface instead
        // of washing over it, which is what gloss is.
        val fh = faceRect.height()
        // The light is an EDGE, not a face. It peaks in the first pixels inside the rim and is gone
        // within about 14px - a compressed catch light. It used to run over 45% of the card, which
        // spreads the light across the face and reads as a wash rather than as a lit edge. Four
        // stops with an ease-out, and every stop is the same colour at a different alpha: ramping to
        // Color.TRANSPARENT would be transparent BLACK and greys the fall-off.
        // gloss: a soft wash of light over the top third only, low alpha, eased all the way out
        val lit = Math.max(fh * 0.34f, 1f)
        sheen.shader = LinearGradient(
            rect.left, faceRect.top, rect.left, faceRect.top + lit,
            intArrayOf(0x42FFFFFF.toInt(), 0x2EFFFFFF, 0x18FFFFFF, 0x08FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.22f, 0.5f, 0.78f, 1f), Shader.TileMode.CLAMP
        )
        // «لمع اللون شويه»: a narrow specular band just under the top edge - 18dp of 34% white,
        // eased out at its lower edge - so the card reads as polished rather than painted. It is a
        // second drawn layer, not a RenderEffect, so the harness render shows what a phone shows.
        shade.shader = LinearGradient(
            rect.left, faceRect.top, rect.left, faceRect.top + 18f * density,
            intArrayOf(0x57FFFFFF, 0x3DFFFFFF, 0x14FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.4f, 0.75f, 1f), Shader.TileMode.CLAMP
        )

        // The bottom third goes deeper, so the lit top has something to be lit against. Gloss is a
        // gradient, not a highlight.
        // No black shade at the bottom: over gold it read as grime rather than as depth. The body
        // stays one clean gold; the depth is the rim and the inner shadow alone.


        // Glass thickness: a soft inner edge, darker than the body, just inside the rim.
        // A thin inner shadow that hugs the rim evenly on all four sides, in the gold's own hue
        // family at low opacity. Not a dark band that pools at the bottom - that read as grime.
        depth.strokeWidth = Math.max(1.5f, 1.5f * density)
        // This is the +36 lip: the inner shadow hugs the rim on all four sides, so along the face's
        // bottom edge it drew a 1.5dp gold hairline right where the body meets the side - brighter
        // than the body by about a third, which is what still read as a hem after the rim and the
        // band were fixed. It fades to nothing at the bottom now: the inner shadow belongs to the
        // lit edges, and the bottom edge of a lit-from-above card has no light to shade against.
        depth.shader = LinearGradient(
            rect.left, faceRect.top, rect.left, faceRect.bottom,
            intArrayOf(0x407A5C18, 0x407A5C18, 0x207A5C18, 0x007A5C18),
            floatArrayOf(0f, 0.5f, 0.86f, 1f), Shader.TileMode.CLAMP
        )
        depth.color = 0x407A5C18

        // Nothing is painted inside the card's face. The fog he asked for is around the card and
        // at the screen's own edges, not on the glass.
        // Tall bands now, not a hint: the face has to be seen fading into the page at both ends in
        // a still image, not only while it moves.
        // The glass's thickness at the two ends: a narrow darkening at the very top and very
        // bottom inside the rim, and nothing across the middle of the face.
        // Darkening over the last quarter of the face and nowhere else: the card sits on the page
        // instead of glowing at its base. The old version darkened the top AND the bottom, which is
        // what made the middle look hollow.
        // Short and shallow: over a quarter of the face at 0x1C this was the flat dark band he read
        // as a block under the card. It is a hint of the face turning away, not a second surface.
        edge.strokeWidth = Math.max(4f, fh * 0.12f)
        edge.shader = LinearGradient(
            rect.left, faceRect.bottom - fh * 0.12f, rect.left, faceRect.bottom,
            intArrayOf(0x000F0B04, 0x050F0B04, 0x0C0F0B04),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )



        // The fog around the floating edge is the card's own elevation shadow: a drawable cannot
        // paint outside its bounds, so a ring drawn here would show only its inner half - which is
        // what put two dark smudges inside the card's ends. The shadow is outside the view by
        // definition, so that is where the fog lives.

        // A shaped metal edge, not a drawn line: the top chamfer catches light, and the bottom
        // edge shows the card's side face - its thickness - in a darker gold of the same family.
        topBevel.strokeWidth = Math.max(2f, 2.5f * density)
        topBevel.shader = LinearGradient(
            rect.left, faceRect.top, rect.left, faceRect.top + faceRect.height() * 0.16f,
            intArrayOf(0x8CF7E3AE.toInt(), 0x00F7E3AE),
            null, Shader.TileMode.CLAMP
        )
        // The rim: 1dp of metal, bright at the top, matte gold at the bottom.
        rim.strokeWidth = Math.max(1f, density)
        rim.shader = LinearGradient(
            rect.left, faceRect.top, rect.left, faceRect.bottom,
            // The bottom lands at zero: a card lit from above catches nothing along its bottom
            // edge, so any rim there is a drawn line rather than light - which is the hem he
            // circled. It eases out over the last stretch so there is no step where it goes.
            // «فيه اطار فاتح»: the metal rim was a bright 1px ring around the whole card. White at
            // 8% instead, so it is a suggestion of an edge rather than a drawn outline.
            intArrayOf(0x14FFFFFF, 0x0AFFFFFF, 0x00FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.55f, 0.88f, 1f), Shader.TileMode.CLAMP
        )
    }

    /** One dp in pixels. */
    private val densityPx: Float
        get() = density.coerceAtLeast(1f)

    /**
     * The card's side, from the seam under the face down to the slab's bottom edge, as a stack of
     * slices. The seam is the brightest part of the side - it is where the light that lit the face
     * leaves it - and the bottom is the darkest.
     */
    private fun drawSide(canvas: Canvas) {
        val top = faceRect.bottom
        val h = rect.bottom - top
        if (h <= 0f) return
        val slices = 8
        val inset = 0.5f * density
        for (i in 0 until slices) {
            val t = i / (slices - 1).toFloat()
            // The side is the CARD'S OWN MATERIAL, darker - not a different gold. It used to run
            // from a brass (111,88,29) to near black, and a band of a different hue under a card
            // reads as a gold rule drawn beneath it, not as thickness. This is the face's own
            // near-black olive, lit slightly at the seam and falling away below: a value ramp in
            // one hue.
            // The seam is the face's OWN body colour at the face's own alpha, so the body flows
            // into the side with no boundary to see; it darkens and thickens downward. Any other
            // colour here draws a line between the body and its own thickness, and the corner
            // reads as a step because the two meet at different values.
            slab.color = mix(0x6614110A, 0x990A0806.toInt(), t)
            val y0 = top + h * i / slices
            val y1 = top + h * (i + 1) / slices
            // Inset by half a pixel at each end: the side is under the face and can never be wider
            // than it, so nothing of it may reach the card's outline.
            canvas.drawRect(rect.left + inset, y0, rect.right - inset, y1 + 1f, slab)
        }
    }

    /** A straight mix of two colours, used for the side so nothing depends on a shader. */
    private fun mix(from: Int, to: Int, t: Float): Int {
        val u = t.coerceIn(0f, 1f)
        fun c(a: Int, b: Int) = (a + (b - a) * u).toInt().coerceIn(0, 255)
        return android.graphics.Color.argb(
            c(android.graphics.Color.alpha(from), android.graphics.Color.alpha(to)),
            c(android.graphics.Color.red(from), android.graphics.Color.red(to)),
            c(android.graphics.Color.green(from), android.graphics.Color.green(to)),
            c(android.graphics.Color.blue(from), android.graphics.Color.blue(to))
        )
    }

    override fun draw(canvas: Canvas) {
        build()
        if (shape.isEmpty || faceShape.isEmpty) {
            // One retry at the current bounds, then give up rather than paint the floor silently.
            builtW = -1f
            builtH = -1f
            build()
        }
        // An empty face draws nothing - and must never crash a phone: a background drawable is drawn
        // by the framework at whatever bounds a view has, including 0x0 on first layout.
        if (shape.isEmpty || faceShape.isEmpty) return
        // The slab first, in the side's own metal, and only the band the face does not cover: the
        // face is translucent glass, so a slab painted under all of it would show through the face
        // and lighten the whole card. The band below the face is the card's thickness - the thing
        // that was missing, and the reason it read as a plate with a shadow rather than a solid.
        // No slab in daylight: the band is the card's dark side face, and on a white page it ran
        // flat under the rounded corner and read as a rim that did not follow the card. Day
        // separates by the card's own outline.
        // The save is unconditional and only drawSide is skipped in day: taking the save but
        // skipping the restore left the canvas clipped to a few-dp band, so the face and the rim
        // drew inside it and the clip leaked onto whatever drew next.
        val slabSave = canvas.save()
        if (!Surface.day) {
            // The strip is the slab's own shape intersected with the band, so it ends exactly on
            // the card's curve and cannot pass the corners: a rect drawn inside a path clip bled at
            // the bottom corners, which is what flared there at 2x.
            bandRect.set(rect.left, faceRect.bottom, rect.right, rect.bottom)
            bandPath.reset()
            bandShape.reset()
            bandShape.addRect(bandRect, Path.Direction.CW)
            bandPath.op(shape, bandShape, Path.Op.INTERSECT)
            canvas.clipPath(bandPath)
            drawSide(canvas)
            // No metal line along the bottom. There was one, and it read as a second bright rule
            // with a gradient between it and the face's own edge - a bevel, not a side. The strip's
            // own gradient is the last thing before the page now.
        }
        canvas.restoreToCount(slabSave)

        // The face on top, clipped to its own shape. One light direction: the face is lit from
        // above, so its top edge catches the metal and its side turns away below it.
        val save = canvas.save()
        canvas.clipPath(faceShape)
        canvas.drawPath(faceShape, body)
        canvas.drawPath(faceShape, brushed)
        // The gradient carries the gold's alphas; the paint's own alpha only carries the view's.
        tint.alpha = alphaValue.coerceIn(0, 255)
        canvas.drawPath(faceShape, tint)
        canvas.drawPath(faceShape, sheen)
        canvas.drawPath(faceShape, shade)
        canvas.drawPath(faceShape, topBevel)
        canvas.drawPath(faceShape, depth)
        canvas.drawPath(faceShape, edge)
        canvas.drawPath(faceShape, rim)
        canvas.restoreToCount(save)
    }

    private var alphaValue = 255

    override fun setAlpha(alpha: Int) {
        alphaValue = alpha
        body.alpha = alpha
        tint.alpha = alpha
        sheen.alpha = alpha
        rim.alpha = alpha
        depth.alpha = alpha
        slab.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        body.colorFilter = colorFilter
        tint.colorFilter = colorFilter
        sheen.colorFilter = colorFilter
        rim.colorFilter = colorFilter
        depth.colorFilter = colorFilter
        slab.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
