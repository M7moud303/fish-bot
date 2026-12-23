package com.fishbot.capture

import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import java.util.ArrayDeque

/**
 * Draws a small fading dot where he taps while recording. It is a pass-through window: it never
 * receives touches, so the game keeps every tap, and it only paints.
 */
class TapMarkerOverlay(context: Context) : View(context) {

    private data class Dot(val x: Float, val y: Float, val at: Long)

    private val dots = ArrayDeque<Dot>()
    // The app's own emerald, the colour that means "the bot did this" everywhere else.
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#10B981") }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#10B981")
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
    }
    private val lifeMs = 550L
    private val radius = dp(15f)

    fun add(x: Float, y: Float) {
        dots.addLast(Dot(x, y, SystemClock.elapsedRealtime()))
        while (dots.size > 12) dots.removeFirst()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.elapsedRealtime()
        var needsMore = false
        for (dot in dots) {
            val age = now - dot.at
            if (age > lifeMs) continue
            needsMore = true
            val progress = age.toFloat() / lifeMs
            val alpha = ((1f - progress) * 220).toInt().coerceIn(0, 255)
            fill.alpha = alpha
            ring.alpha = alpha
            val r = radius * (0.55f + 0.45f * progress)
            canvas.drawCircle(dot.x, dot.y, r, fill)
            canvas.drawCircle(dot.x, dot.y, r + dp(4f), ring)
        }
        while (dots.isNotEmpty() && now - dots.first().at > lifeMs) dots.removeFirst()
        if (needsMore || dots.isNotEmpty()) postInvalidateOnAnimation()
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
