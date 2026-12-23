package com.fishbot.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * A soft surface in the language of the reference he sent: a rounded block a shade above the page,
 * with a very slight vertical gradient (top a touch lighter), a hairline border at low alpha, and a
 * soft tight drop shadow under it so it reads as its own plane.
 *
 * Depth comes from three things only: the shadow, the vertical gradient, and nested boxes sitting
 * visibly darker and inset inside their parent. No bevel, no bright edge, no outline.
 *
 * Composed once into a cached bitmap and drawn as one blit; rebuilt only when the size changes.
 */
class SoftCard(
    private val density: Float,
    private val radiusDp: Float = 18f,
    private val topColor: Int = 0x1EFFFFFF,
    private val bottomColor: Int = 0x14FFFFFF,
    private val borderColor: Int = 0x24FFFFFF,
    private val shadow: Boolean = true,
    private val circle: Boolean = false
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val dstRect = RectF()
    private val blit = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val clearBody = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
    private var cache: android.graphics.Bitmap? = null
    private var cacheKey = 0

    private val shadowRadius = 9f * density
    private val scale = 0.5f
    private val shadowDy = 3f * density

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val pad = if (shadow) (shadowRadius + shadowDy).toInt() + 2 else 0
        val key = b.width() * 31 + b.height() + b.left * 7 + b.top * 13
        if (cache == null || cacheKey != key) {
            val bmp = android.graphics.Bitmap.createBitmap(
                ((b.width() + pad * 2) * scale).toInt().coerceAtLeast(1),
                ((b.height() + pad * 2) * scale).toInt().coerceAtLeast(1),
                android.graphics.Bitmap.Config.ARGB_8888
            )
            val off = Canvas(bmp)
            off.scale(scale, scale)
            off.translate(-b.left.toFloat() + pad, -b.top.toFloat() + pad)
            compose(off, b)
            cache = bmp
            cacheKey = key
        }
        val bmp = cache ?: return
        dstRect.set(
            b.left.toFloat() - pad, b.top.toFloat() - pad,
            b.right.toFloat() + pad, b.bottom.toFloat() + pad
        )
        canvas.drawBitmap(bmp, null, dstRect, blit)
    }

    private fun compose(canvas: Canvas, b: Rect) {
        val r = if (circle) minOf(b.width(), b.height()) / 2f else radiusDp * density
        rect.set(
            b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat()
        )
        if (shadow) {
            // A real soft shadow, drawn once into the cache: tight and low, never a glow.
            // The shadow is cast by a solid shape and that shape is then erased, so what is left is
            // the shadow alone. The card's own fill goes on afterwards and stays translucent: the
            // field behind it has to come through, or every card reads as a black hole in the page.
            paint.style = Paint.Style.FILL
            paint.shader = null
            paint.color = 0xFF000000.toInt()
            paint.setShadowLayer(shadowRadius, 0f, shadowDy, 0x99000000.toInt())
            canvas.drawRoundRect(rect, r, r, paint)
            paint.clearShadowLayer()
            // Opaque white: CLEAR ignores the colour, but a zero colour would leave the paint at
            // alpha 0 and the fill drawn next would vanish with it.
            paint.color = 0xFFFFFFFF.toInt()
            paint.xfermode = clearBody
            canvas.drawRoundRect(rect, r, r, paint)
            paint.xfermode = null
        }
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            0f, b.top.toFloat(), 0f, b.bottom.toFloat(),
            topColor, bottomColor, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, r, r, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f * density
        paint.color = borderColor
        canvas.drawRoundRect(rect, r, r, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Required by Drawable, and never used here.")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        /** A translucent button: low-alpha fill, hairline border, no shadow, colour in the label. */
        fun glass(density: Float, radiusDp: Float = 20f): SoftCard = SoftCard(
            density,
            radiusDp = radiusDp,
            topColor = 0x14FFFFFF,
            bottomColor = 0x0AFFFFFF,
            borderColor = 0x24FFFFFF,
            shadow = false
        )

        /** A nested row: darker than the block it sits in, inset, so the block stays one plane. */
        fun inset(density: Float, radiusDp: Float = 15f): SoftCard = SoftCard(
            density,
            radiusDp = radiusDp,
            topColor = 0x3A000000,
            bottomColor = 0x30000000,
            borderColor = 0x1AFFFFFF,
            shadow = false
        )

        /**
         * A round icon holder with no edge: a soft haze that dies out before the rim, so it
         * dissolves into the card instead of ending on a hairline.
         */
        fun disc(density: Float, lit: Boolean = false): Drawable = SmokeDisc(lit)
    }
}