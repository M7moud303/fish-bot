package com.fishbot.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader

/**
 * The one glass body: five layers, drawn from one place.
 *
 *  1 and 5 - the body: a low-alpha tint, so whatever is behind it comes through and colours it.
 *  3 - the refraction ring: a chromatic bend that runs aqua to white to gold around the inside edge,
 *      gold taken from the bright 303 gold rather than the muted one.
 *  4 - the specular light: a soft radial highlight that sits where the finger is and returns to its
 *      resting place when the finger leaves, plus a crisp outer rim.
 *
 * Every surface that wants glass calls this with its own rectangle, corner radius and light spot;
 * nothing paints its own body. Shaders are built once per size and light position, and a draw
 * allocates nothing.
 */
object GlassBody {

    /** Resting place of the light: high and a little left, the way light falls on a lens. */
    const val REST_X = 0.28f
    const val REST_Y = 0.14f

    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val refraction = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f
    }
    private val highlight = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f
    }
    private val rect = RectF()

    private var builtFor = -1
    private var builtLightX = -1f
    private var builtLightY = -1f

    // White, not gold and aqua: the ring is the edge catching light. The 303 card and its mark are
    // the one gold exception he named («هو هيفضل دهبي»), and they carry their own colour.
    private const val GOLD = 0xFFF2F2F2.toInt()
    private const val AQUA = 0xFFD8D8D8.toInt()

    /**
     * Draw the glass into [canvas] for a rectangle of [w] x [h] with corner [radius].
     * [lightX] and [lightY] are 0..1 across the shape; pass [REST_X]/[REST_Y] for no finger.
     */
    fun draw(
        canvas: Canvas,
        w: Float,
        h: Float,
        radius: Float,
        lightX: Float = REST_X,
        lightY: Float = REST_Y,
        tintAlpha: Int = 24
    ) {
        if (w <= 0f || h <= 0f) return
        val key = (w.toInt() * 31) + h.toInt() + tintAlpha * 7919
        if (builtFor != key) buildSize(w, h, radius, tintAlpha)
        if (builtLightX != lightX || builtLightY != lightY) buildLight(w, h, lightX, lightY)

        rect.set(1.5f, 1.5f, w - 1.5f, h - 1.5f)
        canvas.drawRoundRect(rect, radius, radius, body)
        canvas.drawRoundRect(rect, radius, radius, highlight)
        rect.set(3.5f, 3.5f, w - 3.5f, h - 3.5f)
        canvas.drawRoundRect(rect, (radius - 2f).coerceAtLeast(6f), (radius - 2f).coerceAtLeast(6f), refraction)
        rect.set(1.5f, 1.5f, w - 1.5f, h - 1.5f)
        canvas.drawRoundRect(rect, radius, radius, rim)
    }

    private fun buildSize(w: Float, h: Float, radius: Float, tintAlpha: Int) {
        builtFor = (w.toInt() * 31) + h.toInt() + tintAlpha * 7919
        // The body is only a tint: clear glass is mostly the thing behind it.
        body.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb((tintAlpha + 16).coerceAtMost(90), 255, 255, 255),
                Color.argb((tintAlpha / 2 + 4).coerceAtMost(60), 255, 255, 255),
                Color.argb((tintAlpha + 8).coerceAtMost(80), 255, 255, 255)
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        refraction.shader = LinearGradient(
            0f, 0f, w, h,
            // The ring is not closed: it keeps the aqua end on the lit arc and dies out before the
            // bottom-right corner instead of ending in a bright gold hook.
            intArrayOf(
                withAlpha(AQUA, 120),
                Color.argb(16, 255, 255, 255),
                withAlpha(GOLD, 0)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        rim.shader = LinearGradient(
            0f, 0f, 0f, h,
            // Monotonic, 205 to 40: the rim used to rise again at the bottom (128 against the
            // sides' 52), which is a second light source and draws a lit border round a hollow
            // middle. One light, one direction, no bounce.
            intArrayOf(
                Color.argb(205, 255, 255, 255),
                Color.argb(120, 255, 255, 255),
                Color.argb(40, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        builtLightX = -1f
    }

    private fun buildLight(w: Float, h: Float, lightX: Float, lightY: Float) {
        builtLightX = lightX
        builtLightY = lightY
        highlight.shader = RadialGradient(
            w * lightX.coerceIn(0.05f, 0.95f),
            h * lightY.coerceIn(0.05f, 0.95f),
            maxOf(w, h) * 0.58f,
            // The same white at alpha 0, never Color.TRANSPARENT: that is transparent BLACK, and
            // it greys the edge of the glow.
            intArrayOf(Color.argb(112, 255, 255, 255), Color.argb(0, 255, 255, 255)),
            null,
            Shader.TileMode.CLAMP
        )
    }

    private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)
}
