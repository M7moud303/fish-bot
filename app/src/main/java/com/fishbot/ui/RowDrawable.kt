package com.fishbot.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * The row material: one fill, a two-tone edge that reads brighter along the top, and a continuous
 * corner.
 *
 * The corner is the spec's: a superellipse with curvature 4.6, not a circular arc, which is what
 * makes a card look like it was cut rather than rounded. The path is rebuilt only when the bounds
 * or the radius change, so drawing allocates nothing.
 *
 * The edge is drawn inside the bounds, so no side is ever cut off, and the gradients are built once
 * per size.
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
    /** The specular: #14FFFFFF at the top edge fading to nothing by 35% of the height. */
    private val specular: Int = 0
) : Drawable() {

    private val rect = RectF()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private var rim: LinearGradient? = null
    private var body: LinearGradient? = null
    private var shine: LinearGradient? = null

    /** The spec's curvature, and the segment count each corner is cut into. */
    private val curvature = 4.6f
    private val segments = 14

    private var shapedW = -1f
    private var shapedH = -1f
    private var shapedR = -1f

    override fun onBoundsChange(bounds: Rect) {
        val half = strokePx / 2f
        rect.set(
            bounds.left + half,
            bounds.top + half,
            bounds.right - half,
            bounds.bottom - half
        )
        strokePaint.strokeWidth = strokePx
        body = if (rect.height() > 0f) {
            LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                fill, fillBottom, Shader.TileMode.CLAMP
            )
        } else {
            null
        }
        shine = if (specular != 0 && rect.height() > 0f) {
            LinearGradient(
                rect.left, rect.top, rect.left, rect.top + rect.height() * 0.35f,
                specular, specular and 0x00FFFFFF, Shader.TileMode.CLAMP
            )
        } else {
            null
        }
        rim = if (rect.height() > 0f) {
            LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                rimTop, rimBottom, Shader.TileMode.CLAMP
            )
        } else {
            null
        }
        shapedW = -1f
    }

    private fun corner(): Float =
        if (radiusPx < 0f) minOf(rect.width(), rect.height()) / 2f else radiusPx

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

        // One corner: the superellipse quadrant centred on (cx, cy), sweeping from [from] to [to].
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
        arc(rt - r, t + r, -half, 0.0)      // top right
        arc(rt - r, b - r, 0.0, half)       // bottom right
        arc(l + r, b - r, half, 2 * half)   // bottom left
        arc(l + r, t + r, 2 * half, 3 * half) // top left
        path.close()
        return path
    }

    override fun draw(canvas: Canvas) {
        if (rect.width() <= 0f || rect.height() <= 0f) return
        val outline = shape()
        val gradient = body
        if (gradient != null) {
            fillPaint.shader = gradient
        } else {
            fillPaint.color = fill
        }
        canvas.drawPath(outline, fillPaint)
        fillPaint.shader = null
        shine?.let {
            shinePaint.shader = it
            canvas.drawPath(outline, shinePaint)
            shinePaint.shader = null
        }
        rim?.let {
            strokePaint.shader = it
            canvas.drawPath(outline, strokePaint)
            strokePaint.shader = null
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
