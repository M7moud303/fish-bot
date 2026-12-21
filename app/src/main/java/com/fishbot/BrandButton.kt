package com.fishbot

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.widget.Button

/**
 * A glass button with the 303 mark pressed into its surface: a dark glyph with a light edge under
 * it, so it reads as carved rather than printed.
 *
 * The mark is drawn over the glass and under the label, and only when there is free room beside the
 * label, so it never sits under the words.
 */
class BrandButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : Button(context, attrs) {

    private val carved = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xB3000000.toInt()
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        isFakeBoldText = true
    }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33FFFFFF
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        isFakeBoldText = true
    }

    override fun draw(canvas: Canvas) {
        background?.let {
            it.setBounds(0, 0, width, height)
            it.draw(canvas)
        }
        drawMark(canvas)
        // Label and everything else the button normally paints.
        super.onDraw(canvas)
    }

    private fun drawMark(canvas: Canvas) {
        val h = height.toFloat()
        if (h <= 0f) return
        val size = h * 0.40f
        carved.textSize = size
        edge.textSize = size
        val markWidth = carved.measureText("303")
        val label = text?.toString().orEmpty()
        val labelWidth = if (label.isEmpty()) 0f else paint.measureText(label)
        val gap = resources.displayMetrics.density * 8f
        val free = (width - labelWidth) / 2f - gap
        // No room beside the label: leave the surface plain rather than put the mark under the words.
        if (free < markWidth * 0.5f + gap) return
        val cx = (free / 2f)
        val baseline = h / 2f - (carved.descent() + carved.ascent()) / 2f
        val lift = resources.displayMetrics.density
        canvas.drawText("303", cx, baseline + lift, edge)
        canvas.drawText("303", cx, baseline, carved)
    }
}
