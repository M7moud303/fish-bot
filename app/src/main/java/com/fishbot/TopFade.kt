package com.fishbot

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

/**
 * The top of the page: the same fade the bottom edge already has, mirrored. Opaque black at the
 * very top edge, still opaque under the floating pill, then easing to fully transparent with no
 * visible boundary anywhere in between. Content dissolves as it scrolls up into it and is never
 * cut across.
 *
 * It is the mirror of bg_bottom_fog, with the opaque part stretched down to the pill's bottom so
 * the pill always sits on solid black rather than on a half-faded row.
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
        // Four stops rather than two: solid at the top, solid under the pill, a long soft tail,
        // and nothing at the end. The tail is what lets a card's own top edge emerge gradually
        // instead of arriving at full brightness in one line.
        val mid = ((opaqueUntil + 1f) / 2f).coerceIn(opaqueUntil + 0.01f, 0.99f)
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
