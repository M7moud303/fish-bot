package com.fishbot

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/**
 * The top of the page: solid black from the very top edge down to just past the pill, so content
 * scrolls under it and disappears cleanly. Nothing below it is darkened.
 */
class TopFade @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val paint = Paint().apply { color = 0xFF000000.toInt() }

    /** Kept so callers can still set it; the band is solid now, so it changes nothing. */
    var opaqueUntil: Float = 1f
        set(value) {
            field = value.coerceIn(0.05f, 1f)
            invalidate()
        }

    init {
        isClickable = false
        isFocusable = false
    }

    override fun onDraw(canvas: Canvas) {
        val h = height
        if (h <= 0) return
        // Solid, with no dissolve at the bottom edge: a heading is either clear of the band or
        // behind it. A gradient here is what made text look half eaten while the page scrolled.
        canvas.drawRect(0f, 0f, width.toFloat(), h.toFloat(), paint)
    }
}
