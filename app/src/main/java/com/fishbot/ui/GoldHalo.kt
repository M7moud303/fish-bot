package com.fishbot.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * The pool of light the 303 card sits in: his «حوله ضباب» - a blur of the card's own gold bleeding
 * outward past its edges, so the card floats on black instead of being cut out of it.
 *
 * It is a radial gradient and nothing else: no bitmap, no blur pass, no work per frame. The centre
 * is the card's own centre and the radius reaches a little past its corners, which is what makes it
 * read as light coming off the card rather than as a glow painted on the page.
 *
 * This is the only blur on home. Everywhere else the black field and the card's own rim do the work.
 */
class GoldHalo(private val density: Float) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        val cx = bounds.exactCenterX()
        // The card's centre, not the block's: the block carries the card plus the air above it.
        val cy = bounds.top + bounds.height() * 0.46f
        val radius = (bounds.height() * 0.62f).coerceAtLeast(1f)
        paint.shader = RadialGradient(
            cx, cy, radius,
            intArrayOf(0x59F0D078, 0x2EF0D078, 0x0FF0D078, 0x00F0D078),
            floatArrayOf(0f, 0.55f, 0.8f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        canvas.drawRect(bounds, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
