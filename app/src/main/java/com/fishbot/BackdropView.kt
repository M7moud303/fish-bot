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

/**
 * The page backdrop: a near-black base with three soft colour glows.
 *
 * The glows are tinted by the capture state - calm neutral while idle, warm red while capturing,
 * amber while paused - and they blend from one palette into the next instead of swapping, so the
 * page warms up slowly and never flashes. The app blurs this view on API 31+, which is what turns
 * the cards above it into frosted glass.
 */
class BackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val base = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BASE }
    private val wash = Paint(Paint.ANTI_ALIAS_FLAG)

    private var glowA: RadialGradient? = null
    private var glowB: RadialGradient? = null
    private var glowC: RadialGradient? = null

    private var palette: IntArray = IDLE_PALETTE.copyOf()
    private var animator: ValueAnimator? = null

    /** One of [IDLE], [CAPTURING] or [PAUSED]. Setting the same value twice does nothing. */
    var state: Int = IDLE
        set(value) {
            if (field == value) return
            field = value
            fadeTo(
                when (value) {
                    CAPTURING -> CAPTURE_PALETTE
                    PAUSED -> PAUSED_PALETTE
                    else -> IDLE_PALETTE
                }
            )
        }

    /** Blends the current glow colours into [target] over most of a second. */
    private fun fadeTo(target: IntArray) {
        animator?.cancel()
        val from = palette.copyOf()
        if (width == 0 || height == 0) {
            palette = target.copyOf()
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                palette = IntArray(3) { i -> mix(from[i], target[i], t) }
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

    private fun buildShaders() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val long = maxOf(w, h)
        glowA = RadialGradient(
            w * 0.86f, h * 0.04f, long * 0.78f,
            palette[0], Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        glowB = RadialGradient(
            w * 0.06f, h * 0.86f, long * 0.66f,
            palette[1], Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        glowC = RadialGradient(
            w * 0.55f, h * 1.02f, long * 0.55f,
            palette[2], Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        buildShaders()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, h, base)
        for (shader in arrayOf(glowA, glowB, glowC)) {
            if (shader == null) continue
            wash.shader = shader
            canvas.drawRect(0f, 0f, w, h, wash)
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

        private const val BASE: Int = 0xFF050507.toInt()

        /** Very faint cool slate while nothing is running. */
        private val IDLE_PALETTE = intArrayOf(0x123A4A5C, 0x102A3A4B, 0x0E345A48)

        /** A restrained red wash while the screen is being captured. */
        private val CAPTURE_PALETTE = intArrayOf(0x18FF453A, 0x14FF6B5E, 0x0EFF9F0A)

        /** A restrained amber wash while capture is paused. */
        private val PAUSED_PALETTE = intArrayOf(0x18FF9F0A, 0x14FFC44D, 0x0EFFD60A)
    }
}
