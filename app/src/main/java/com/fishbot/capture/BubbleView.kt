package com.fishbot.capture

import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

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

    private val edge = Paint(Paint.ANTI_ALIAS_FLAG)
    private var edgeShader: RadialGradient? = null
    private var edgeRadius = 0f

    init {
        // The bubble is the same glass as every row in the app: the kit's squircle at its roundest,
        // with the kit's rim and its fixed highlight. Nothing is painted per frame but the glyph.
        background = Surface.disc(context, false)
    }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gloss = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.2f)
        color = 0x59FFFFFF
    }
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8D9BB0.toInt() }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF453A.toInt() }
    private val clip = RectF()
    private val glyphPath = android.graphics.Path()

    private var shaderState = -1
    private var shaderRadius = 0f

    /** Where the specular light sits, 0..1 across the disc; moved by the finger, never per frame. */
    private var lightX = com.fishbot.ui.GlassBody.REST_X
    private var lightY = com.fishbot.ui.GlassBody.REST_Y

    /** The finger is on the glass: the light follows it, and comes back on release. */
    fun lightAt(x: Float, y: Float) {
        val w = width.coerceAtLeast(1).toFloat()
        val h = height.coerceAtLeast(1).toFloat()
        lightX = (x / w).coerceIn(0.05f, 0.95f)
        lightY = (y / h).coerceIn(0.05f, 0.95f)
        moveKitLight()
        invalidate()
    }

    /** The kit's highlight moves with the finger and nothing else. */
    private fun moveKitLight() {
        val squircle = background as? com.iosfeel.SquircleDrawable ?: return
        squircle.highlightBiasX = lightX * 2f - 1f
        squircle.highlightBiasY = lightY * 2f - 1f
        background = squircle
    }

    fun lightRest() {
        if (lightX == com.fishbot.ui.GlassBody.REST_X && lightY == com.fishbot.ui.GlassBody.REST_Y) return
        lightX = com.fishbot.ui.GlassBody.REST_X
        lightY = com.fishbot.ui.GlassBody.REST_Y
        moveKitLight()
        invalidate()
    }

    var state: Int = IDLE
        set(value) {
            if (field != value) {
                field = value
                shaderState = -1
                invalidate()
            }
        }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    /** The same neutral glass the rest of the app wears: no warm tint of its own. */
    private fun baseColor(): Int = 0xE0101418.toInt()

    private fun lightColor(): Int = 0xFF1E242B.toInt()

    /** The glyph carries the state, the way the 303 rectangle does. */
    private fun stateColor(): Int = when (state) {
        PAUSED -> Surface.stateColor(context, Surface.State.PAUSED)
        RECORDING, CAPTURING -> Surface.stateColor(context, Surface.State.RUNNING)
        else -> Surface.stateColor(context, Surface.State.REST)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(cx, cy) - dp(7f)
        if (r <= 0f) return

        glyph.color = stateColor()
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
