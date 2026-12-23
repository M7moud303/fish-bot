package com.fishbot.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * The round holder behind an icon: a haze, not a circle.
 *
 * It is the same holder every row uses, with no outline at all - a soft white glow, strongest just
 * inside the middle and gone before it reaches the edge, so the holder dissolves into the card
 * instead of ending on a hairline. The glyph sits on top as its own view and stays crisp: the smoke
 * is the edge, never a blur over the icon.
 *
 * Two radial gradients built once per size and reused: two filled circles per draw, no allocation.
 */
class SmokeDisc(private val lit: Boolean = false) : Drawable() {

    private val haze = Paint(Paint.ANTI_ALIAS_FLAG)
    private val core = Paint(Paint.ANTI_ALIAS_FLAG)
    private var builtFor = -1

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val r = minOf(b.width(), b.height()) / 2f
        if (r <= 0f) return
        if (builtFor != b.width() * 31 + b.height()) {
            val cx = b.exactCenterX()
            val cy = b.exactCenterY()
            // The smoke: brightest just inside the middle, gone well before the rim.
            haze.shader = RadialGradient(
                cx, cy, r,
                intArrayOf(
                    if (lit) 0x4AFFFFFF else 0x30FFFFFF,
                    if (lit) 0x26FFFFFF else 0x18FFFFFF,
                    0x00FFFFFF
                ),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
            // A whisper of shade under the glyph, so a light icon still reads on the haze.
            core.shader = RadialGradient(
                cx, cy, r,
                intArrayOf(0x38000000, 0x1C000000, 0x00000000),
                floatArrayOf(0f, 0.55f, 0.95f),
                Shader.TileMode.CLAMP
            )
            builtFor = b.width() * 31 + b.height()
        }
        canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r, core)
        canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r, haze)
    }

    override fun setAlpha(alpha: Int) {
        haze.alpha = alpha
        core.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        haze.colorFilter = colorFilter
        core.colorFilter = colorFilter
    }

    @Deprecated("Required by Drawable, and never used here.")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
