package com.fishbot

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.widget.Button

/**
 * A glass button with the 303 mark pressed into its surface: a dark glyph with a light edge under
 * it, so it reads as carved rather than printed, and it sits behind the button's own label.
 */
class BrandButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : Button(context, attrs) {

    private val carved = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99000000.toInt()
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        isFakeBoldText = true
    }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x40FFFFFF
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        isFakeBoldText = true
    }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        if (h > 0f) {
            val size = h * 0.46f
            carved.textSize = size
            edge.textSize = size
            val baseline = h / 2f - (carved.descent() + carved.ascent()) / 2f
            val cx = width / 2f
            val lift = resources.displayMetrics.density
            // light edge just below the glyph, then the dark glyph: a pressed-in mark
            canvas.drawText("303", cx, baseline + lift, edge)
            canvas.drawText("303", cx, baseline, carved)
        }
        super.onDraw(canvas)
    }
}
