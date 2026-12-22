package com.fishbot

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

/**
 * The top of the page: opaque black from the very top edge down to the pill's bottom edge, then a
 * short smooth dissolve (about 28dp) to fully transparent. Nothing below the tail is darkened, so
 * the band hugs 303 and the pill instead of covering the page.
 */
class TopFade @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val paint = Paint()
    private var shader: Shader? = null

    /** Fraction of the height that stays fully opaque; the rest fades out. */
    var opaqueUntil: Float = 0.6f
        set(value) {
            field = value.coerceIn(0.05f, 0.98f)
            shader = null
            invalidate()
        }

    init {
        isClickable = false
        isFocusable = false
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        shader = null
    }

    override fun onDraw(canvas: Canvas) {
        val h = height
        if (h <= 0) return
        // Four stops over a short tail: solid, solid at the pill's bottom, half way down the tail,
        // then nothing. The tail is what lets a card edge emerge softly instead of stepping.
        val mid = (opaqueUntil + (1f - opaqueUntil) * 0.55f).coerceIn(opaqueUntil + 0.01f, 0.99f)
        val s = shader ?: LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(
                0xFF000000.toInt(), 0xFF000000.toInt(), 0x3D000000, 0x00000000
            ),
            floatArrayOf(0f, opaqueUntil, mid, 1f),
            Shader.TileMode.CLAMP
        ).also {
            shader = it
            paint.shader = it
        }
        paint.shader = s
        canvas.drawRect(0f, 0f, width.toFloat(), h.toFloat(), paint)
    }
}
