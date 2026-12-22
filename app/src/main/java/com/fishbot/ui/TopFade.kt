package com.fishbot.ui

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/**
 * The top of the page: a solid band in the backdrop's own top colour, so content scrolls under it
 * and disappears cleanly without a seam. Nothing below it is darkened.
 */
class TopFade @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    // Two steps of the backdrop's own top colours, so the band meets the field without a seam.
    private val paint = Paint()
    private var shader: android.graphics.LinearGradient? = null
    private var builtFor = 0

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
        // Nothing to draw: the backdrop is the background now, and a band on top of it only ever
        // produced a seam where it ended. Kept as a view so the page keeps its top padding.
    }
}
