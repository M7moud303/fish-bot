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
 * Dark polished metal with gold light on it. Not a gold fill.
 *
 * The body is near-black with a brown undertone; the gold is a narrow, sharp specular band, a much
 * fainter second reflection low on the card, fine horizontal brush streaks, and crisp edges. A broad
 * soft band over half the card reads as beige paint, which is what he rejected twice.
 */
class GoldPlate(
    private val radiusPx: Float,
    /** How much of the plate's dark body covers what is behind it: 1 is solid metal, less lets a
     *  blurred backdrop through while the gold light stays at full strength on top. */
    private val bodyAlpha: Float = 1f
) : Drawable() {

    companion object {
        /** 0: the band as specified. 1: 30% narrower and the body darker still. */
        @JvmField
        var variant: Int = 0
    }

    private val density = android.content.res.Resources.getSystem().displayMetrics.density
    private val base = Paint(Paint.ANTI_ALIAS_FLAG)
    private val band = Paint(Paint.ANTI_ALIAS_FLAG)
    private val low = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mask = Paint(Paint.ANTI_ALIAS_FLAG)
    private var midTop = 0f
    private var midBottom = 0f
    private val streak = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private val path = Path()
    private var builtForWidth = -1f
    private var builtForHeight = -1f

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        super.onBoundsChange(bounds)
        rect.set(bounds)
        builtForWidth = -1f
    }

    private fun build() {
        val w = rect.width()
        val h = rect.height()
        if (w <= 0f || h <= 0f) return
        if (w == builtForWidth && h == builtForHeight) return
        builtForWidth = w
        builtForHeight = h

        path.reset()
        path.addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW)

        // Near-black with a brown undertone, not gold-brown.
        val top = if (variant == 1) 0xFF0D0904.toInt() else 0xFF120C05.toInt()
        val bottom = if (variant == 1) 0xFF1B1308.toInt() else 0xFF241A0B.toInt()
        base.alpha = (255f * bodyAlpha).toInt().coerceIn(0, 255)
        base.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(top, bottom), null, Shader.TileMode.CLAMP
        )

        // The specular band: 7% of the card tall, its peak at 25% of the height, gone within about
        // 20dp above and below the peak. Variant 1 is 30% narrower than that.
        val bandHeight = Math.max(h * 0.14f, 18f * density)
        val peakY = rect.top + h * 0.25f
        val bandTop = peakY - bandHeight / 2f
        band.shader = LinearGradient(
            rect.left, bandTop, rect.left, bandTop + bandHeight,
            intArrayOf(0x00FFEFC4, 0xF2FFEFC4.toInt(), 0x00FFEFC4),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        bandShaderTop = bandTop
        bandShaderBottom = bandTop + bandHeight

        // A warm lift across the middle third: the face reads gold-black rather than grey-black.
        mid.shader = LinearGradient(
            rect.left, rect.top + h * 0.30f, rect.left, rect.top + h * 0.70f,
            intArrayOf(0x002A1C0C, 0x1A2A1C0C, 0x002A1C0C),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        midTop = rect.top + h * 0.30f
        midBottom = rect.top + h * 0.70f

        // A second, much fainter reflection low on the card: two light sources, not one.
        val lowTop = rect.top + h * 0.68f
        low.shader = LinearGradient(
            rect.left, lowTop, rect.left, lowTop + h * 0.18f,
            intArrayOf(0x00FFF6DC, 0x0FFFF6DC, 0x00FFF6DC),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        lowShaderTop = lowTop
        lowShaderBottom = lowTop + h * 0.18f

        // Fine horizontal brush streaks across the face.
        streak.color = if (variant == 1) 0x0DFFFFFF else 0x0FFFFFFF

        // One stroke that follows the rounded outline: light at the top edge, dark at the bottom.
        rim.strokeWidth = Math.max(1.2f, h * 0.010f)
        rim.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(0xE6FFF3D0.toInt(), 0x33FFF3D0, 0xB3000000.toInt()),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )

        // The band dies out before the card's ends, the way light does on a rounded bar.
        mask.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.top,
            intArrayOf(0x00FFFFFF, 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0x00FFFFFF),
            floatArrayOf(0f, 0.15f, 0.85f, 1f),
            Shader.TileMode.CLAMP
        )
        mask.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
    }

    private var bandShaderTop = 0f
    private var bandShaderBottom = 0f
    private var lowShaderTop = 0f
    private var lowShaderBottom = 0f

    override fun draw(canvas: Canvas) {
        build()
        if (path.isEmpty) return

        val outer = canvas.save()
        // Everything is clipped to the card's rounded outline: nothing may leak past a corner.
        canvas.clipPath(path)
        canvas.drawPath(path, base)
        canvas.drawRect(rect.left, midTop, rect.right, midBottom, mid)

        // The band, tilted, then masked at both ends so it dies out before the card's ends the way
        // light does on a rounded polished bar instead of running to the corner.
        val layer = canvas.saveLayer(rect, null)
        val tilt = canvas.save()
        canvas.rotate(2.5f, rect.centerX(), rect.centerY())
        canvas.drawRect(rect.left, bandShaderTop, rect.right, bandShaderBottom, band)
        canvas.restoreToCount(tilt)
        canvas.drawRect(rect, mask)
        canvas.restoreToCount(layer)

        canvas.drawRect(rect.left, lowShaderTop, rect.right, lowShaderBottom, low)

        // Brush streaks: one hairline every few dp, clipped to the plate.
        val step = Math.max(3f, rect.height() / 28f)
        var y = rect.top + step
        while (y < rect.bottom) {
            canvas.drawRect(rect.left, y, rect.right, y + 1f, streak)
            y += step
        }
        canvas.restoreToCount(outer)

        // The edge follows the outline, inside the clip.
        val rimSave = canvas.save()
        canvas.clipPath(path)
        canvas.drawPath(path, rim)
        canvas.restoreToCount(rimSave)
    }

    override fun setAlpha(alpha: Int) {
        base.alpha = alpha
        band.alpha = alpha
        low.alpha = alpha
        streak.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        base.colorFilter = colorFilter
        band.colorFilter = colorFilter
        low.colorFilter = colorFilter
        streak.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
