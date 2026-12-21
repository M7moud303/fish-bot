package com.fishbot

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator

/** A single soft state-coloured halo centered on the fixed capture pill. */
class BackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val wash = Paint(Paint.ANTI_ALIAS_FLAG)
    private var glow: RadialGradient? = null
    private var centerX = Float.NaN
    private var centerY = Float.NaN

    private var tint: Int = IDLE_TINT
    private var animator: ValueAnimator? = null

    /** One of [IDLE], [CAPTURING] or [PAUSED]. Setting the same value twice does nothing. */
    var state: Int = IDLE
        set(value) {
            if (field == value) return
            field = value
            fadeTo(
                when (value) {
                    CAPTURING -> CAPTURE_TINT
                    PAUSED -> PAUSED_TINT
                    else -> IDLE_TINT
                }
            )
        }

    /** Blend state changes without a flash, then rebuild the one centered radial halo. */
    private fun fadeTo(target: Int) {
        animator?.cancel()
        val from = tint
        if (width == 0 || height == 0) {
            tint = target
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 700L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                tint = mix(from, target, anim.animatedValue as Float)
                buildShaders()
                invalidate()
            }
        }.also { it.start() }
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        val inv = 1f - t
        return Color.argb(
            (Color.alpha(a) * inv + Color.alpha(b) * t).toInt(),
            (Color.red(a) * inv + Color.red(b) * t).toInt(),
            (Color.green(a) * inv + Color.green(b) * t).toInt(),
            (Color.blue(a) * inv + Color.blue(b) * t).toInt()
        )
    }

    fun setGlowCenter(x: Float, y: Float) {
        centerX = x
        centerY = y
        buildShaders()
        invalidate()
    }

    private fun buildShaders() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val density = resources.displayMetrics.density
        val cx = if (centerX.isNaN()) w / 2f else centerX
        val cy = if (centerY.isNaN()) 112f * density else centerY
        val middle = Color.argb(
            (Color.alpha(tint) * 0.42f).toInt(),
            Color.red(tint), Color.green(tint), Color.blue(tint)
        )
        glow = RadialGradient(
            cx, cy, 270f * density,
            intArrayOf(tint, middle, Color.TRANSPARENT),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        buildShaders()
    }

    override fun onDraw(canvas: Canvas) {
        glow?.let {
            wash.shader = it
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), wash)
            wash.shader = null
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    companion object {
        const val IDLE = 0
        const val CAPTURING = 1
        const val PAUSED = 2

        private val IDLE_TINT = Color.argb(0x32, 10, 132, 255)
        private val CAPTURE_TINT = Color.argb(0x36, 255, 69, 58)
        private val PAUSED_TINT = Color.argb(0x36, 255, 159, 10)
    }
}
