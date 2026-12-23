package com.fishbot.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * The card material: one smoked glass, drawn the way the 303 hero draws it.
 *
 * Two looks live here, chosen by [Chrome.cardMaterial]:
 *
 *  - GLASS (his default): the five layers of the hero card - a low white body tint, a soft light
 *    from the upper left, the aqua-to-gold refraction ring on the inside edge and the hairline rim.
 *    The light always comes from the upper left, never mirrored for RTL, and its intensity follows
 *    the element's height so a small row does not blow out while a tall panel does not go flat.
 *  - FLAT (build 175): the dark fill with the vertical specular over the top third.
 *
 * Either way the corner is the spec's superellipse at curvature 4.6f. Everything is built when the
 * bounds change, so drawing allocates nothing.
 */
class RowDrawable(
    private val fill: Int,
    /** The fill at the bottom edge: a gradient reads as depth, one flat fill reads as grey. */
    private val fillBottom: Int = fill,
    /** Corner radius in pixels, or a negative value for a full round (a disc). */
    private val radiusPx: Float,
    private val rimTop: Int,
    private val rimBottom: Int,
    private val strokePx: Float,
    /** The flat look's specular: #14FFFFFF at the top edge fading to nothing by 35% of the height. */
    private val specular: Int = 0,
    /** True for the smoked glass, false for the flat card of 175. */
    private val glass: Boolean = false,
    /** The screen density, so the light can be scaled by the element's real height. */
    private val density: Float = 1f,
    /** The body tint: the hero's is 24. */
    private val tintAlpha: Int = 24,
    /**
     * His reference mockup: the KPI card's top edge reaches full width 26px into a 124px card, so a
     * corner is about 0.21 of the element's height. When this is above zero the radius is that
     * fraction of the height, never below [minRadiusPx].
     */
    private val radiusFraction: Float = 0f,
    private val minRadiusPx: Float = 0f
) : Drawable() {

    private val rect = RectF()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bendPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()

    private var rim: LinearGradient? = null
    private var body: LinearGradient? = null
    private var shine: LinearGradient? = null
    private var tint: LinearGradient? = null
    private var light: RadialGradient? = null
    private var bend: LinearGradient? = null

    /** The spec's curvature, and the segment count each corner is cut into. */
    private val curvature = 4.6f
    private val segments = 14

    private var shapedW = -1f
    private var shapedH = -1f
    private var shapedR = -1f

    /** The hero's light: the bright 303 gold and the aqua the refraction runs through. */
    private val aqua = 0xFF7DD3FC.toInt()
    private val lightGold = 0xFFF2D79E.toInt()

    override fun onBoundsChange(bounds: Rect) {
        val half = strokePx / 2f
        rect.set(
            bounds.left + half,
            bounds.top + half,
            bounds.right - half,
            bounds.bottom - half
        )
        strokePaint.strokeWidth = strokePx
        bendPaint.strokeWidth = 2.4f
        val h = rect.height()
        val w = rect.width()
        body = if (h > 0f) {
            LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                fill, fillBottom, Shader.TileMode.CLAMP
            )
        } else {
            null
        }
        shine = if (specular != 0 && h > 0f) {
            // Full width, top edge to 35% of the height: one vertical fade, no corner light.
            LinearGradient(
                rect.left, rect.top, rect.left, rect.top + h * 0.35f,
                specular, specular and 0x00FFFFFF, Shader.TileMode.CLAMP
            )
        } else {
            null
        }
        rim = if (h > 0f) {
            LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                rimTop, rimBottom, Shader.TileMode.CLAMP
            )
        } else {
            null
        }
        if (glass && w > 0f && h > 0f) {
            // The body: the hero's own three-stop white tint, top to bottom.
            tint = LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                intArrayOf(
                    Color.argb((tintAlpha + 16).coerceAtMost(90), 255, 255, 255),
                    Color.argb((tintAlpha / 2 + 4).coerceAtMost(60), 255, 255, 255),
                    Color.argb((tintAlpha + 8).coerceAtMost(80), 255, 255, 255)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
            // The light: always from the upper left. Its strength follows the element's height, so a
            // 56dp row gets a third of the hero's and a tall panel is not a white sheet.
            // The light dies by 45% of the card's shorter side, so it sits in the corner of a small
            // card instead of filling it, and it is capped so a row's peak never runs past the
            // hero's own light. Without both, a small card is entirely inside the highlight and
            // reads as a grey slab.
            val heightDp = h / density
            // Bigger card, softer light: the peak stays near the corner and the average never
            // climbs far above the hero's own.
            val strength = (64f / heightDp).coerceIn(0.45f, 1f)
            val radius = minOf(w, h) * 0.5f
            val peak = (86f * strength).toInt()
            // The centre hugs the top-left corner, measured in the card's own height, so a wide row
            // gets a corner glow rather than a bright disc floating in the middle of it.
            light = RadialGradient(
                rect.left + minOf(w * 0.28f, h * 0.55f),
                rect.top + h * 0.22f,
                radius,
                Color.argb(peak, 255, 255, 255),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            bend = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(
                    withAlpha(aqua, 120),
                    Color.argb(16, 255, 255, 255),
                    withAlpha(lightGold, 118)
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        shapedW = -1f
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha shl 24)

    private fun corner(): Float {
        if (radiusPx < 0f) return minOf(rect.width(), rect.height()) / 2f
        if (radiusFraction > 0f) {
            return maxOf(minRadiusPx, rect.height() * radiusFraction)
        }
        return radiusPx
    }

    /**
     * The outline. A disc stays a disc; everything else is a superellipse corner of the spec's
     * curvature, sampled only when the size or the radius changed.
     */
    private fun shape(): Path {
        val w = rect.width()
        val h = rect.height()
        val r = minOf(corner(), minOf(w, h) / 2f)
        if (w == shapedW && h == shapedH && r == shapedR) return path
        shapedW = w
        shapedH = h
        shapedR = r
        path.reset()
        if (w <= 0f || h <= 0f) return path
        if (radiusPx < 0f) {
            path.addOval(rect, Path.Direction.CW)
            return path
        }
        if (r <= 0f) {
            path.addRect(rect, Path.Direction.CW)
            return path
        }
        val e = (2f / curvature).toDouble()
        val l = rect.left
        val t = rect.top
        val rt = rect.right
        val b = rect.bottom

        fun arc(cx: Float, cy: Float, from: Double, to: Double) {
            for (i in 0..segments) {
                val a = from + (to - from) * i / segments
                val c = cos(a)
                val s = sin(a)
                val x = cx + r * (if (c < 0) -1f else 1f) * abs(c).pow(e).toFloat()
                val y = cy + r * (if (s < 0) -1f else 1f) * abs(s).pow(e).toFloat()
                if (i == 0 && from == -Math.PI / 2) path.moveTo(x, y) else path.lineTo(x, y)
            }
        }

        val half = Math.PI / 2.0
        arc(rt - r, t + r, -half, 0.0)        // top right
        arc(rt - r, b - r, 0.0, half)         // bottom right
        arc(l + r, b - r, half, 2 * half)     // bottom left
        arc(l + r, t + r, 2 * half, 3 * half) // top left
        path.close()
        return path
    }

    override fun draw(canvas: Canvas) {
        if (rect.width() <= 0f || rect.height() <= 0f) return
        val outline = shape()
        // A fill is drawn first when the surface carries a colour of its own (the gold card, the
        // pressed state, a dot). The glass then sits on top of it.
        if (fill != 0) {
            val gradient = body
            if (gradient != null) fillPaint.shader = gradient else fillPaint.color = fill
            canvas.drawPath(outline, fillPaint)
            fillPaint.shader = null
        }
        if (glass) {
            tint?.let {
                tintPaint.shader = it
                canvas.drawPath(outline, tintPaint)
                tintPaint.shader = null
            }
            light?.let {
                lightPaint.shader = it
                canvas.drawPath(outline, lightPaint)
                lightPaint.shader = null
            }
            bend?.let {
                bendPaint.shader = it
                canvas.drawPath(outline, bendPaint)
                bendPaint.shader = null
            }
        } else {
            shine?.let {
                shinePaint.shader = it
                canvas.drawPath(outline, shinePaint)
                shinePaint.shader = null
            }
        }
        rim?.let {
            strokePaint.shader = it
            canvas.drawPath(outline, strokePaint)
            strokePaint.shader = null
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        tintPaint.alpha = alpha
        lightPaint.alpha = alpha
        bendPaint.alpha = alpha
        strokePaint.alpha = alpha
        shinePaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        tintPaint.colorFilter = colorFilter
        lightPaint.colorFilter = colorFilter
        bendPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
        shinePaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
