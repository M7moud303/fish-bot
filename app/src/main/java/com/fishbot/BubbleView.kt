package com.fishbot

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

/**
 * The collapsed floating bubble: a small glassy disc that only redraws when its state changes.
 * Green while capturing, amber while paused, grey when capture is off. A white dot marks
 * recording, a pause glyph marks the paused state.
 */
class BubbleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x59000000 }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gloss = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.2f)
        color = 0x59FFFFFF
    }
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8CC0FF.toInt() }
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF453A.toInt() }
    private val clip = RectF()
    private val glyphPath = android.graphics.Path()

    private var shaderState = -1
    private var shaderRadius = 0f

    var state: Int = IDLE
        set(value) {
            if (field != value) {
                field = value
                shaderState = -1
                invalidate()
            }
        }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    /** Dark glass body; the state shows through the glyph and the faint halo, not a colour fill. */
    private fun baseColor(): Int = 0xFF1C2027.toInt()

    private fun lightColor(): Int = 0xFF343A44.toInt()

    /** The halo only whispers, and lifts a little with state. */
    private fun haloColor(): Int = when (state) {
        CAPTURING, RECORDING -> 0x333FD0C9
        PAUSED -> 0x339C9BFF
        else -> 0x2E4C8DFF
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(cx, cy) - dp(10f)
        if (r <= 0f) return

        // Faint halo around the glass disc: no ring, no centre, just a hint of light.
        halo.shader = RadialGradient(
            cx, cy, r * 1.42f,
            intArrayOf(haloColor(), (haloColor() and 0x00FFFFFF) or 0x0F000000, 0x00000000),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r * 1.42f, halo)

        // Soft shadow under the disc.
        canvas.drawCircle(cx, cy + dp(2f), r * 0.98f, shadow)

        if (shaderState != state || shaderRadius != r) {
            body.shader = RadialGradient(
                cx - r * 0.35f, cy - r * 0.45f, r * 1.75f,
                intArrayOf(lightColor(), baseColor()),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            shaderState = state
            shaderRadius = r
        }
        canvas.drawCircle(cx, cy, r, body)

        // Glass gloss: a soft white wash across the top half.
        clip.set(cx - r, cy - r, cx + r, cy + r)
        canvas.save()
        canvas.clipRect(clip)
        gloss.shader = android.graphics.LinearGradient(
            0f, cy - r, 0f, cy + r * 0.35f,
            0x40FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, gloss)
        canvas.restore()

        // Same edge light as the panels: a segment on the top and one on the bottom, nothing on
        // the sides, so the disc reads as glass instead of a drawn ring.
        clip.set(cx - r + dp(0.6f), cy - r + dp(0.6f), cx + r - dp(0.6f), cy + r - dp(0.6f))
        ring.strokeWidth = dp(1.1f)
        ring.color = 0x40FFFFFF
        canvas.drawArc(clip, 248f, 44f, false, ring)
        ring.color = 0x2BFFFFFF
        canvas.drawArc(clip, 68f, 44f, false, ring)

        // A glyph is always drawn, so the bubble never reads as an empty circle:
        // pause bars while capturing, a play triangle when stopped or paused, a dot while recording.
        when (state) {
            CAPTURING -> {
                val bw = r * 0.17f
                val bh = r * 0.44f
                val gap = r * 0.13f
                canvas.drawRoundRect(cx - gap - bw, cy - bh, cx - gap, cy + bh, bw * 0.6f, bw * 0.6f, glyph)
                canvas.drawRoundRect(cx + gap, cy - bh, cx + gap + bw, cy + bh, bw * 0.6f, bw * 0.6f, glyph)
            }
            RECORDING -> canvas.drawCircle(cx, cy, r * 0.3f, dot)
            else -> {
                val h = r * 0.42f
                val w = r * 0.52f
                glyphPath.reset()
                glyphPath.moveTo(cx - w * 0.42f, cy - h)
                glyphPath.lineTo(cx + w * 0.58f, cy)
                glyphPath.lineTo(cx - w * 0.42f, cy + h)
                glyphPath.close()
                canvas.drawPath(glyphPath, glyph)
            }
        }
        glyph.alpha = 255
    }

    companion object {
        const val IDLE = 0
        const val CAPTURING = 1
        const val RECORDING = 2
        const val PAUSED = 3

        private val GREEN: Int = 0xFF30D158.toInt()
        private val AMBER: Int = 0xFFFF9F0A.toInt()
        private val GREY: Int = 0xFF8E8E93.toInt()
    }
}
