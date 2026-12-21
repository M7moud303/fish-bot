package com.fishbot

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/**
 * The floating bubble itself: a plain round view that only redraws when its state changes.
 * Green while the screen is being captured, grey when it is not.
 */
class BubbleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x40000000 }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
        color = Color.WHITE
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    var state: Int = IDLE
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(cx, cy) - dp(3f)
        body.color = if (state == IDLE) GREY else GREEN
        canvas.drawCircle(cx, cy + dp(1.5f), r, shadow)
        canvas.drawCircle(cx, cy, r, body)
        canvas.drawCircle(cx, cy, r - dp(0.75f), ring)
        if (state == RECORDING) canvas.drawCircle(cx, cy, r * 0.32f, dot)
    }

    companion object {
        const val IDLE = 0
        const val CAPTURING = 1
        const val RECORDING = 2

        private val GREEN: Int = 0xFF34C759.toInt()
        private val GREY: Int = 0xFF8E8E93.toInt()
    }
}
