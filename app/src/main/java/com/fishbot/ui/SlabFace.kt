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
 * A card's body, in the dark metal.
 *
 * The gold card has always been an object: its face is lit at the top edge, it turns away toward
 * the bottom, and it has a side you can see. Every other card on home was one flat fill with a rim
 * drawn round it, which is what he called a painted rectangle. This is the same construction in the
 * dark tone, so a card reads as a slab standing on the page instead of as a shape painted on it:
 *
 *  - a face that is a vertical ramp, lighter at the top where the light lands and deeper at the
 *    bottom where it turns away;
 *  - a soft specular across the top, so the light has somewhere to be;
 *  - a side face: a band of the card's own thickness along the bottom edge;
 *  - one rim, brighter along the top than the bottom, the same rim the tiles already had.
 *
 * No blur and no capture here: this is the body only, so it costs one path and three paints per
 * card and nothing per frame.
 */
class SlabFace(
    private val density: Float,
    /** The corner, in dp. The rows and the tiles both use the row radius. */
    private val radiusDp: Float = Surface.ROW_RADIUS_DP,
    /**
     * True for a body that must not show what is under it.
     *
     * A card over a page can afford its face to be slightly see-through - the page behind it is the
     * page. A control floating over a scrolling list cannot: a row reads straight through the words.
     */
    private val opaque: Boolean = false,
    /**
     * The body's own colours, so a button can wear the same construction in its own fill.
     *
     * The card keeps the defaults: the dark metal measured off the tiles he pointed at. A button
     * passes its fill's ramp instead, and gets the identical light - a lit top, a face falling away,
     * a visible side - in the tone it is supposed to be.
     */
    private val faceTopColor: Int = FACE_TOP,
    private val faceMidColor: Int = FACE_MID,
    private val faceBottomColor: Int = FACE_BOTTOM,
    private val sideColor: Int = SIDE,
    /** How much of the bottom is the piece's side, in dp. A pressed button is thinner, so it sinks. */
    private val thicknessDp: Float = THICK_DP,
    /**
     * The rim's two ends. A surface that floats carries a step more light than a resting one, so the
     * eye reads it as nearer without anything about its shape changing.
     */
    private val rimTop: Int = RIM_TOP,
    private val rimBottom: Int = RIM_BOTTOM
) : Drawable() {

    private companion object {
        /** How much of the card is its side, in dp. */
        const val THICK_DP = 3f
        // The dark metal, measured against the tiles he pointed at: the face is a ramp around the
        // (38,39,44) their fill reads as, lit at the top and deeper at the bottom.
        const val FACE_TOP = 0xE62E2F35.toInt()
        const val FACE_MID = 0xE625262B.toInt()
        const val FACE_BOTTOM = 0xE61B1C20.toInt()
        const val SIDE = 0xFF121316.toInt()
        const val RIM_TOP = 0x66FFFFFF
        const val RIM_BOTTOM = 0x22FFFFFF
        const val SPECULAR = 0x1AFFFFFF
    }

    private val face = Paint(Paint.ANTI_ALIAS_FLAG)
    private val specular = Paint(Paint.ANTI_ALIAS_FLAG)
    private val side = Paint(Paint.ANTI_ALIAS_FLAG)
    /**
     * The reflections: one language, on every card and every button body, lit from the top like
     * everything else in the app.
     *
     *  - the specular across the upper face, which the slab already carried;
     *  - the rim, brighter along the top than the bottom, which is the edge catching light;
     *  - this, a very soft sheen low on the face, as if the light is bouncing back up inside the
     *    body. It is a gradient to nothing at both ends, so it has no edge to see.
     */
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }

    /**
     * The lit top as a curve rather than a hairline.
     *
     * «تجسيم»: a 1px stroke of even white along the top edge is a drawn border - the eye reads it as
     * an outline because nothing about it varies. This is 2dp, and its alpha runs from nothing at
     * both corners to white across the middle, which is what a rounded edge catching light looks
     * like. It is clipped to the top of the piece so it cannot run down the sides.
     */
    private val lit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }

    /**
     * The underside: the face darkening as it turns away from the light.
     *
     * Inside the shape, over the bottom fifth, so the outline still closes and no square corner can
     * appear under the rounded ones. This is the part that was missing - without it the bottom of a
     * piece was a colour step, not a turn.
     */
    private val turn = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()
    private var builtW = -1f
    private var builtH = -1f

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return
        val r = (radiusDp * density).coerceAtMost(minOf(w, h) / 2f)
        rect.set(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
        path.reset()
        path.addRoundRect(rect, r, r, Path.Direction.CW)
        if (builtW != w || builtH != h) build(w, h)
        canvas.drawPath(path, face)
        canvas.drawPath(path, specular)
        // The bounce: inside the body only, so it cannot lift the outline.
        val bounce = canvas.save()
        canvas.clipPath(path)
        canvas.drawRect(rect.left, rect.top + h * 0.55f, rect.right, rect.bottom, sheen)
        canvas.restoreToCount(bounce)
        // The turn away from the light, inside the body and under the side band.
        val under = canvas.save()
        canvas.clipPath(path)
        canvas.drawRect(rect.left, rect.top + h * 0.78f, rect.right, rect.bottom, turn)
        canvas.restoreToCount(under)
        // The lit top: the top of the piece only, brightest in its middle.
        val glow = canvas.save()
        canvas.clipRect(rect.left, rect.top, rect.right, rect.top + r + 2f * density)
        canvas.drawPath(path, lit)
        canvas.restoreToCount(glow)
        // The side: the last few dp of the card, inside its own curve, so the outline still closes
        // and no square corner can appear under the rounded ones.
        val save = canvas.save()
        canvas.clipPath(path)
        canvas.drawRect(rect.left, rect.bottom - thicknessDp * density, rect.right, rect.bottom, side)
        canvas.restoreToCount(save)
        canvas.drawPath(path, rim)
    }

    private fun build(w: Float, h: Float) {
        builtW = w
        builtH = h
        val top = rect.top
        val bottom = rect.bottom
        val faceTop = if (opaque) faceTopColor or 0xFF000000.toInt() else faceTopColor
        val faceMid = if (opaque) faceMidColor or 0xFF000000.toInt() else faceMidColor
        val faceBottom = if (opaque) faceBottomColor or 0xFF000000.toInt() else faceBottomColor
        // Four stops with the crest above the middle and a steeper fall below it: the asymmetry is
        // what reads as a curved face. A linear ramp is what a flat fill looks like.
        face.shader = LinearGradient(
            rect.left, top, rect.left, bottom,
            intArrayOf(faceTop, crest(faceTop), faceMid, faceBottom),
            floatArrayOf(0f, 0.14f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        specular.shader = LinearGradient(
            rect.left, top, rect.left, top + h * 0.42f,
            intArrayOf(SPECULAR, 0x00000000),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        // Lowest in the middle of its band, nothing at either end: a bounce, not a band.
        sheen.shader = LinearGradient(
            rect.left, top + h * 0.55f, rect.left, bottom,
            intArrayOf(0x00000000, 0x0DFFFFFF, 0x00000000),
            floatArrayOf(0f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )
        // The light along the top edge, nothing at either corner: a curve, not a border.
        lit.shader = LinearGradient(
            rect.left, top, rect.right, top,
            intArrayOf(0x00FFFFFF, 0x8CFFFFFF.toInt(), 0x8CFFFFFF.toInt(), 0x00FFFFFF),
            floatArrayOf(0f, 0.3f, 0.7f, 1f),
            Shader.TileMode.CLAMP
        )
        // The turn: transparent until the last fifth, then black at the edge, inside the shape.
        turn.shader = LinearGradient(
            rect.left, top + h * 0.78f, rect.left, bottom,
            intArrayOf(0x00000000, 0x66000000),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        side.color = sideColor
        rim.shader = LinearGradient(
            rect.left, top, rect.left, bottom,
            intArrayOf(rimTop, rimBottom),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    /** The crest: the face's top colour lifted a step, so the highlight has a body of its own. */
    private fun crest(color: Int): Int {
        fun lift(v: Int) = (v + (255 - v) * 0.13f).toInt().coerceIn(0, 255)
        return android.graphics.Color.argb(
            android.graphics.Color.alpha(color),
            lift(android.graphics.Color.red(color)),
            lift(android.graphics.Color.green(color)),
            lift(android.graphics.Color.blue(color))
        )
    }

    /**
     * The piece's own outline, so a view that sets an elevation casts a shadow of this shape.
     *
     * Resting surfaces stay at 0: a card set into the page must not cast, and on this door
     * elevation also decides the draw order - a row at 4dp would draw over the fog. The floating
     * pieces are the ones that lift, and this is what lets the platform draw their drop.
     */
    override fun getOutline(outline: android.graphics.Outline) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return
        val r = (radiusDp * density).coerceAtMost(minOf(w, h) / 2f)
        outline.setRoundRect(bounds, r)
    }

    override fun setAlpha(alpha: Int) {
        face.alpha = alpha
        specular.alpha = alpha
        side.alpha = alpha
        rim.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        face.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
