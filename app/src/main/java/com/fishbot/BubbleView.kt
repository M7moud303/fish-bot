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
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD9A441.toInt() }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF453A.toInt() }
    private val carved = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xB3000000.toInt()
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
        isFakeBoldText = true
    }
    private val carvedEdge = Paint(carved)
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

    /** Dark warm glass body; the state shows through the glyph, not a colour fill. */
    private fun baseColor(): Int = 0xFF17140F.toInt()

    private fun lightColor(): Int = 0xFF2C2620.toInt()

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(cx, cy) - dp(10f)
        if (r <= 0f) return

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
            0f, cy - r, 0f, cy + r * 0.30f,
            0x26FFD98A, 0x00FFD98A, Shader.TileMode.CLAMP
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

        // The 303 pressed into the disc, small and low, so the bubble speaks the same language as
        // the buttons without the mark fighting the state glyph.
        carved.textSize = r * 0.38f
        carvedEdge.textSize = r * 0.38f
        carvedEdge.color = 0x33FFFFFF
        val markY = cy + r * 0.74f
        canvas.drawText("303", cx, markY + dp(0.6f), carvedEdge)
        canvas.drawText("303", cx, markY, carved)

        // A glyph is always drawn, so the bubble never reads as an empty circle:
        // pause bars while capturing, a play triangle when stopped or paused, a dot while recording.
        canvas.save()
        canvas.translate(0f, -r * 0.16f)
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
        canvas.restore()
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
