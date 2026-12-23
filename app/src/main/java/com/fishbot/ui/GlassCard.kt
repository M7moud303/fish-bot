package com.fishbot.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * The 303 hero card's exact component, as a drawable every card can wear.
 *
 * There is no material of its own here: it calls [GlassBody] with the hero's own values - the same
 * body tint, the same radial light at its resting place in the upper left, the same refraction ring,
 * the same rim - and only the bounds differ. Nothing is scaled, clamped or softened for small
 * elements, because that is what made the cards drift away from the card he pointed at.
 */
class GlassCardDrawable(
    private val radiusPx: Float,
    private val tintAlpha: Int = 24,
    /** A press brightens the glass; nothing else changes. */
    private val pressed: Boolean = false
) : Drawable() {

    private val rect = RectF()
    private val pressPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onBoundsChange(bounds: Rect) {
        rect.set(bounds)
    }

    override fun draw(canvas: Canvas) {
        val w = rect.width()
        val h = rect.height()
        if (w <= 0f || h <= 0f) return
        canvas.save()
        canvas.translate(rect.left, rect.top)
        GlassBody.draw(canvas, w, h, radiusPx, GlassBody.REST_X, GlassBody.REST_Y, tintAlpha)
        if (pressed) {
            pressPaint.color = Color.argb(26, 255, 255, 255)
            canvas.drawRoundRect(1.5f, 1.5f, w - 1.5f, h - 1.5f, radiusPx, radiusPx, pressPaint)
        }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {
        pressPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        pressPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
