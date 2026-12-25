package dev.glasskit

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/**
 * Small glass toggle: a rounded track that turns green with a white thumb that slides.
 * No animation and no library, so it costs nothing while the capture loop is running.
 */
class GlassSwitch @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackWash = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * resources.displayMetrics.density
    }
    private var builtForH = -1
    private var builtForState = false
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF2FFFFFF.toInt() }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1A000000 }
    private val thumbEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * resources.displayMetrics.density
        color = 0x33000000
    }
    private val rect = RectF()
    // The 303, pressed into the knob: a dark glyph with a light edge under it, so it reads as
    // carved into the thumb rather than printed on it. It sits just under the knob's highlight.
    private val carved = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xB3000000.toInt()
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
        isFakeBoldText = true
    }
    private val carvedEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x38FFFFFF
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
        isFakeBoldText = true
    }

    private var checkedState = false
    private var listener: ((Boolean) -> Unit)? = null
    /** Thumb travel, 0 at rest on the off side, 1 on the on side. Animated, so both states move the same. */
    private var travel = 0f
    private var animator: android.animation.ValueAnimator? = null

    var isChecked: Boolean
        get() = checkedState
        set(value) = applyChecked(value, true)

    init {
        isClickable = true
        isFocusable = true
    }

    fun onCheckedChange(block: (Boolean) -> Unit) {
        listener = block
    }

    /** Sets the state without notifying, for redrawing from the service's own state. */
    fun setCheckedQuietly(value: Boolean) {
        if (checkedState == value) return
        checkedState = value
        travel = if (value) 1f else 0f
        invalidate()
    }

    private fun applyChecked(value: Boolean, notify: Boolean) {
        if (checkedState == value) return
        checkedState = value
        slideTo(if (value) 1f else 0f)
        invalidate()
        if (notify) listener?.invoke(value)
    }

    /** The same travel in both directions: one duration, one curve, so on and off feel alike. */
    private fun slideTo(target: Float) {
        animator?.cancel()
        if (!isAttachedToWindow) {
            travel = target
            return
        }
        animator = android.animation.ValueAnimator.ofFloat(travel, target).apply {
            duration = TRAVEL_MS
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { travel = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    /**
     * One size, everywhere. The measure ignores what a layout asked for: a toggle that is 51dp on
     * one page and 62dp on another is the drift he caught, so the component owns its own size and
     * every screen gets the same switch.
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(dp(WIDTH_DP), dp(HEIGHT_DP))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /**
     * The track wears the same water-glass material as every other control: a translucent capsule
     * with a specular rim, washed with the state colour when on. Shaders are built once per size,
     * never in the draw loop.
     */
    private fun buildTrackShaders(h: Float) {
        builtForH = height
        builtForState = checkedState
        // Off is a light white frost; on is the app's own gold, lit at the top and turning away at
        // the bottom like every other solid in the material. It used to be a harder white frost, and
        // near-white on a near-black page is the one thing on the screen that belonged to no other
        // material - the switch is the mark, so it wears the mark's gold when it is on.
        val on = checkedState
        // The on-state is the card's gold, not a brighter one: measured against the card beside it,
        // the first gold came out at (183,158,82) against the card's brightest edge line at
        // (111,88,29) - nearly three times it, which reads as plastic next to metal. It is now built
        // around (120,100,45) at the seam and darker at the bottom, so it is brighter than the
        // card's face and never brighter than the card's own metal.
        // The on-track is the locked gold, #BE9335, with its own darker underside so the pill still
        // turns away from the light; the off-track is untouched.
        // Daylight: the off track is a light grey pill with its own rim, and the on track is the
        // lighter gold. The night off-track is a white frost, which on a light page is invisible -
        // the knob would be a white disc on the card.
        val (top, bottom) = trackColours(on)
        trackPaint.shader = android.graphics.LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(top, bottom),
            floatArrayOf(0f, 1f),
            android.graphics.Shader.TileMode.CLAMP
        )
        rimPaint.shader = android.graphics.LinearGradient(
            0f, 0f, 0f, h,
            if (checkedState) intArrayOf(0xCC9C8446.toInt(), 0x66503C12.toInt(), 0x999C8446.toInt())
            else if (dayMode) intArrayOf(0xFFB9BFC8.toInt(), 0xFFB9BFC8.toInt(), 0xFFB9BFC8.toInt())
            else intArrayOf(0xAFFFFFFF.toInt(), 0x33FFFFFF, 0x59FFFFFF),
            floatArrayOf(0f, 0.5f, 1f),
            android.graphics.Shader.TileMode.CLAMP
        )
        trackWash.color = if (checkedState) 0x66D4AF37 else Color.TRANSPARENT
    }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val w = width.toFloat()
        val r = h / 2f
        rect.set(0f, 0f, w, h)
        if (builtForH != height || builtForState != checkedState) {
            buildTrackShaders(h)
        }
        canvas.drawRoundRect(rect, r, r, trackPaint)
        canvas.drawRoundRect(rect, r, r, rimPaint)

        val radius = (r * THUMB_FRACTION) * if (isPressed) 1.07f else 1f
        val cx = r + travel * (w - 2 * r)
        canvas.drawCircle(cx, r + r * 0.05f, radius, shadowPaint)
        canvas.drawCircle(cx, r, radius, thumbPaint)
        // On the hard frost the thumb is white on near-white, so it keeps its own edge.
        if (checkedState) canvas.drawCircle(cx, r, radius - r * 0.03f, thumbEdge)

        // 303 carved into the knob, low enough to stay clear of its top highlight and readable
        // whether the switch is on or off, because the knob is the same light surface in both.
        val size = radius * 0.82f
        carved.textSize = size
        carvedEdge.textSize = size
        val baseline = r + radius * 0.12f - (carved.descent() + carved.ascent()) / 2f
        canvas.drawText("303", cx, baseline + dp(1), carvedEdge)
        canvas.drawText("303", cx, baseline, carved)

    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isPressed = true
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP -> {
                isPressed = false
                invalidate()
                if (isEnabled) performClick()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                isPressed = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        applyChecked(!checkedState, true)
        return true
    }

    /**
     * The track's two colours for this state and this theme.
     *
     * One expression, read by the paint and by the test: a palette that only exists in a `when`
     * inside onDraw cannot be asserted, and a flag nobody sets cannot be caught.
     */
    fun trackColours(on: Boolean): Pair<Int, Int> = when {
        on -> 0xF2BE9335.toInt() to 0xF29A7429.toInt()
        dayMode -> 0xFFECEFF3.toInt() to 0xFFE3E7EC.toInt()
        else -> 0x2EFFFFFF to 0x14FFFFFF
    }

    companion object {
        /**
         * The theme the switch is drawn in.
         *
         * Set once, before any page is built, by whoever applies the app's theme: the night
         * off-track is a white frost and the day off-track is a light grey pill with its own rim,
         * and a white frost on a light page is a knob with no track under it.
         */
        @Volatile
        var dayMode: Boolean = false
            private set

        /** The one place the theme is applied to the switch. */
        fun applyDayMode(day: Boolean) {
            dayMode = day
        }

        // White frost, two depths: off is a light frost, on is the hard frosted white he asked for.
        /** The one size and the one travel time every toggle in the app shares. */
        // Width only: the capsule got shorter, the height and the round thumb stayed as they were.
        const val WIDTH_DP = 52
        const val HEIGHT_DP = 30
        const val TRAVEL_MS = 160L
        /** The thumb is this share of the track's half-height, so it scales with the switch. */
        const val THUMB_FRACTION = 0.86f
    }
}
