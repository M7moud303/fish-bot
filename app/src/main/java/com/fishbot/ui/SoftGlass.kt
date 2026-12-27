package com.fishbot.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * A glass surface: the page behind it, sampled and bent at the rim.
 *
 * There is one blur in the app, the page capture taken when a page opens. Every element draws that
 * same bitmap into its own rounded shape, aligned to where the element sits on screen, so a card and
 * an icon circle show the content that is actually behind them at no extra blur cost.
 *
 * On top of it, per element: a refraction ring (the same region redrawn slightly enlarged, clipped
 * to a few pixels just inside the rim), a rim gradient bright at the top, a short specular arc at the
 * top left, an inner shadow along the bottom, a low-alpha tint of the surface colour, and a tight low
 * shadow under the element. Nothing spills outside the element.
 *
 * [variant] sets how strong all of that is: 0 quiet, 1 middle, 2 heavy.
 */
class SoftGlass(
    private val fillColor: Int,
    private val density: Float,
    private val radiusDp: Float = 20f,
    private val circle: Boolean = false,
    private val lit: Boolean = false,
    private val variant: Int = variantNow
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val ringRect = RectF()
    private val grownRect = RectF()
    private val srcRect = RectF()
    private val dstRect = RectF()
    private val matrix = Matrix()
    private val shapePath = Path()
    private val ringPath = Path()
    private var cache: android.graphics.Bitmap? = null
    private var cacheKey = 0
    private var rimShader: Shader? = null
    private var bottomShader: Shader? = null
    private var builtFor = 0

    private val rimWidth = when (variant) { 0 -> 1.2f; 2 -> 2.6f; else -> 1.8f } * density
    private val ringWidth = when (variant) { 0 -> 1.5f; 2 -> 5f; else -> 3f } * density
    private val ringScale = when (variant) { 0 -> 1.008f; 2 -> 1.03f; else -> 1.015f }
    private val ringAlpha = when (variant) { 0 -> 0.05f; 2 -> 0.30f; else -> 0.18f }
    private val rimTop = when (variant) { 0 -> 0x40; 2 -> 0xAA; else -> 0x7A }
    private val rimMid = when (variant) { 0 -> 0x14; 2 -> 0x40; else -> 0x2B }
    private val rimEnd = when (variant) { 0 -> 0x08; 2 -> 0x14; else -> 0x0D }
    private val arcAlpha = when (variant) { 0 -> 0.05f; 2 -> 0.22f; else -> 0.13f }
    private val bottomShadow = when (variant) { 0 -> 0.06f; 2 -> 0.26f; else -> 0.15f }
    private val tintScale = when (variant) { 0 -> 0.45f; 2 -> 1f; else -> 0.8f }

    private fun build(b: Rect) {
        val key = b.width() * 31 + b.height() + variant * 977 + (if (lit) 7 else 0)
        if (builtFor == key) return
        builtFor = key
        val top = ((if (lit) (rimTop + 0x20).coerceAtMost(0xFF) else rimTop) shl 24) or 0xFFFFFF
        rimShader = LinearGradient(
            0f, b.top.toFloat(), 0f, b.bottom.toFloat(),
            intArrayOf((rimEnd shl 24) or 0xFFFFFF, (rimMid shl 24) or 0xFFFFFF, top),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        // Light comes from below, so the inside shadow sits along the top edge.
        bottomShader = LinearGradient(
            0f, b.top.toFloat(), 0f, b.top + b.height() * 0.45f,
            intArrayOf(((bottomShadow * 255).toInt() shl 24), 0x00000000),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private fun radiusFor(b: Rect): Float =
        if (circle) minOf(b.width(), b.height()) / 2f else radiusDp * density

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val pad = 0
        val key = b.width() * 31 + b.height() + variant * 977 + (if (lit) 7 else 0) +
            PageBackdrop.generation * 7919 + b.left * 13 + b.top * 17
        if (cache == null || cacheKey != key) {
            val bmp = android.graphics.Bitmap.createBitmap(
                b.width() + pad * 2, b.height() + pad * 2, android.graphics.Bitmap.Config.ARGB_8888
            )
            val off = Canvas(bmp)
            off.translate(-b.left.toFloat() + pad, -b.top.toFloat() + pad)
            compose(off, b, canvas)
            cache = bmp
            cacheKey = key
        }
        val bmp = cache ?: return
        canvas.drawBitmap(bmp, b.left.toFloat() - pad, b.top.toFloat() - pad, null)
    }

    /**
     * Build the element's glass once: the sampled backdrop, the refraction ring, the tint, the inner
     * shadow, the rim and the arc. [screen] is the live canvas, used only to read where this element
     * sits on the page so the sample lines up.
     */
    private fun compose(canvas: Canvas, b: Rect, screen: Canvas) {
        val r = radiusFor(b)

        // Nothing is drawn outside the shape: no outer bloom, no rings, no coloured fringe. The
        // depth of the surface comes from the tint and the inside-only highlight, not from a shadow
        // that leaves the outline.

        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = fillColor
        paint.alpha = (tintScale * 255).toInt().coerceIn(0, 255)
        shape(canvas, b, r, 0f)
        paint.alpha = 255

        // The edge: a soft frosted band, not a line and not a highlight. The outline is feathered
        // over a couple of pixels, the surface just inside it is a touch lighter, and a fine grain
        // sits in the band only. The bottom gets a slightly stronger dose than the top.
        val band = (3f * density).coerceAtLeast(2f)

        paint.style = Paint.Style.STROKE
        paint.shader = null
        for (i in 0..2) {
            paint.strokeWidth = 1f * density
            paint.color = (((0x12 - i * 0x05).coerceAtLeast(0x03)) shl 24) or 0xFFFFFF
            shape(canvas, b, r, (i + 0.5f) * density)
        }

        canvas.save()
        ringPath.reset()
        ringPath.addRoundRect(
            RectF(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat()),
            r, r, Path.Direction.CW
        )
        val innerBand = RectF(
            b.left.toFloat() + band, b.top.toFloat() + band,
            b.right.toFloat() - band, b.bottom.toFloat() - band
        )
        ringPath.addRoundRect(
            innerBand, (r - band).coerceAtLeast(1f), (r - band).coerceAtLeast(1f), Path.Direction.CCW
        )
        canvas.clipPath(ringPath)
        paint.style = Paint.Style.FILL
        paint.shader = android.graphics.BitmapShader(
            noise(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT
        )
        paint.color = 0xFFFFFFFF.toInt()
        paint.alpha = 30
        canvas.drawRect(
            b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), paint
        )
        canvas.save()
        canvas.clipRect(
            b.left.toFloat(), b.top + b.height() * 0.55f,
            b.right.toFloat(), b.bottom.toFloat()
        )
        paint.alpha = 52
        canvas.drawRect(
            b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), paint
        )
        canvas.restore()
        paint.alpha = 255
        paint.shader = null
        canvas.restore()

        // A touch lighter right inside the band, so the edge reads as material rather than a line.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = band
        paint.color = 0x0DFFFFFF
        shape(canvas, b, r, band)
        paint.shader = null
    }

    private fun clipToShape(canvas: Canvas, b: Rect, r: Float) {
        shapePath.reset()
        if (circle) {
            shapePath.addCircle(
                b.exactCenterX(), b.exactCenterY(),
                minOf(b.width(), b.height()) / 2f, Path.Direction.CW
            )
        } else {
            shapePath.addRoundRect(
                RectF(
                    b.left.toFloat(), b.top.toFloat(),
                    b.right.toFloat(), b.bottom.toFloat()
                ),
                r, r, Path.Direction.CW
            )
        }
        canvas.clipPath(shapePath)
    }

    private fun shape(canvas: Canvas, b: Rect, r: Float, pad: Float) {
        if (circle) {
            canvas.drawCircle(
                b.exactCenterX(), b.exactCenterY(),
                (minOf(b.width(), b.height()) / 2f - pad).coerceAtLeast(1f), paint
            )
            return
        }
        rect.set(
            b.left.toFloat() + pad, b.top.toFloat() + pad,
            b.right.toFloat() - pad, b.bottom.toFloat() - pad
        )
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
        /** Which strength the whole app draws with right now. */
        @JvmField
        var variantNow: Int = 1

        /** One fine noise tile for every frosted edge in the app: white, alpha only, seamless. */
        private var noiseTile: android.graphics.Bitmap? = null

        /**
         * Drops the noise tile, for a phone that is short of memory.
         *
         * This one is recycled: it is only ever read by the draw pass, which is the same main thread the
         * trim arrives on, so there is no match holding it. It is built again on the next frosted edge,
         * which is a 64 by 64 loop.
         */
        fun releaseNoiseTile() {
            val tile = noiseTile ?: return
            noiseTile = null
            if (!tile.isRecycled) tile.recycle()
        }

        fun noise(): android.graphics.Bitmap {
            noiseTile?.let { return it }
            val size = 64
            val bmp = android.graphics.Bitmap.createBitmap(
                size, size, android.graphics.Bitmap.Config.ARGB_8888
            )
            val pixels = IntArray(size * size)
            val random = java.util.Random(7L)
            for (i in pixels.indices) {
                val a = random.nextInt(56) + 8
                pixels[i] = (a shl 24) or 0xFFFFFF
            }
            bmp.setPixels(pixels, 0, size, 0, 0, size, size)
            noiseTile = bmp
            return bmp
        }
    }
}
