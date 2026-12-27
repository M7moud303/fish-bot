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
        face.shader = LinearGradient(
            rect.left, top, rect.left, bottom,
            intArrayOf(faceTop, faceMid, faceBottom),
            floatArrayOf(0f, 0.52f, 1f),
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
        side.color = sideColor
        rim.shader = LinearGradient(
            rect.left, top, rect.left, bottom,
            intArrayOf(rimTop, rimBottom),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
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
