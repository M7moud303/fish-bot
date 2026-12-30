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
    private var builtForDay = false
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF2FFFFFF.toInt() }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1A000000 }
    private val thumbEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * resources.displayMetrics.density
        color = 0x33000000
    }
    private val rect = RectF()

    private var checkedState = false
    private var listener: ((Boolean) -> Unit)? = null
    /** Thumb travel, 0 at rest on the off side, 1 on the on side. Animated, so both states move the same. */
    private var travel = 0f
    private var animator: android.animation.ValueAnimator? = null

    var isChecked: Boolean
        get() = checkedState
        // Not a press: a state written from the service's own reading must not come back through the
        // listener as if he had flipped it. The touch path calls performClick, which is the one place a
        // press is reported.
        set(value) = applyChecked(value, false)

    init {
        isClickable = true
        isFocusable = true
    }

    fun onCheckedChange(block: (Boolean) -> Unit) {
        listener = block
    }

    /** Sets the state without notifying, for redrawing from the service's own state. */
    fun setCheckedQuietly(value: Boolean) {
        // The animator from the last press is still running: left alone it lands on the value it was
        // heading for and undoes the one just written from the service's reading.
        animator?.cancel()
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
        builtForDay = dayMode
        // «مفيش لون خالص»: one material everywhere, achromatic, with the 303 card and its mark as
        // the single named exception. A switch is not the mark. The on-state reads by fill and by
        // the knob's position - a solid white track against the off-state's frost - never by hue.
        // This was gold for a while, on the reasoning that the switch was the mark; that reasoning
        // is what he kept catching as leftover colour, so it is gone and should not come back.
        val on = checkedState
        val (top, bottom) = trackColours(on)
        trackPaint.shader = android.graphics.LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(top, bottom),
            floatArrayOf(0f, 1f),
            android.graphics.Shader.TileMode.CLAMP
        )
        rimPaint.shader = android.graphics.LinearGradient(
            0f, 0f, 0f, h,
            if (checkedState) intArrayOf(0xFFFFFFFF.toInt(), 0x99C9CFD8.toInt(), 0xCCFFFFFF.toInt())
            else if (dayMode) intArrayOf(0xFFB9BFC8.toInt(), 0xFFB9BFC8.toInt(), 0xFFB9BFC8.toInt())
            else intArrayOf(0xAFFFFFFF.toInt(), 0x33FFFFFF, 0x59FFFFFF),
            floatArrayOf(0f, 0.5f, 1f),
            android.graphics.Shader.TileMode.CLAMP
        )
        trackWash.color = if (checkedState) 0x33FFFFFF else Color.TRANSPARENT
    }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val w = width.toFloat()
        val r = h / 2f
        rect.set(0f, 0f, w, h)
        // The day reading belongs in the key: the rim's colours depend on it, so a switch redrawn after
        // the theme changed kept the shader built for the other one.
        if (builtForH != height || builtForState != checkedState || builtForDay != dayMode) {
            buildTrackShaders(h)
        }
        canvas.drawRoundRect(rect, r, r, trackPaint)
        canvas.drawRoundRect(rect, r, r, rimPaint)

        // The knob follows the track: white on the frost when off, near-black on the solid white
        // track when on. Achromatic both ways, and the state reads by fill and by where the knob is.
        thumbPaint.color = if (checkedState) 0xFF15171B.toInt() else 0xF2FFFFFF.toInt()
        val radius = (r * THUMB_FRACTION) * if (isPressed) 1.07f else 1f
        val cx = r + travel * (w - 2 * r)
        canvas.drawCircle(cx, r + r * 0.05f, radius, shadowPaint)
        canvas.drawCircle(cx, r, radius, thumbPaint)
        // On the hard frost the thumb is white on near-white, so it keeps its own edge.
        if (checkedState) canvas.drawCircle(cx, r, radius - r * 0.03f, thumbEdge)

        // The knob carries no glyph. It used to have "303" carved into it, which put the app's name
        // on all six switches at once and read as a defect rather than as a mark: a control says
        // on or off by its position and its colour, and the name belongs on the card, once.

    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // A switch that is not clickable is a drawing of the state, and the cell around it is the control
        // that carries the press. Swallowing the touch here flipped the drawing and saved nothing - the
        // press did nothing, and the next rebuild put the switch back where it was. That is one cause for
        // every switch on the page, not one per switch.
        if (!isEnabled || !isClickable) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isPressed = true
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP -> {
                isPressed = false
                invalidate()
                performClick()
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
        // On is a solid, bright white against the off-state's frost: the fill and the knob carry it.
        on -> 0xF2FFFFFF.toInt() to 0xE6D8DDE4.toInt()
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
