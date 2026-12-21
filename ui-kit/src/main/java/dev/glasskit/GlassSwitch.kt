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

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = OFF }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF2FFFFFF.toInt() }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1A000000 }
    private val rect = RectF()
    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCCFFD98A.toInt()
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }

    private var checkedState = false
    private var listener: ((Boolean) -> Unit)? = null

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
        invalidate()
    }

    private fun applyChecked(value: Boolean, notify: Boolean) {
        if (checkedState == value) return
        checkedState = value
        invalidate()
        if (notify) listener?.invoke(value)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolve(widthMeasureSpec, dp(51)),
            resolve(heightMeasureSpec, dp(31))
        )
    }

    private fun resolve(spec: Int, fallback: Int): Int = when (MeasureSpec.getMode(spec)) {
        MeasureSpec.EXACTLY -> MeasureSpec.getSize(spec)
        MeasureSpec.AT_MOST -> minOf(MeasureSpec.getSize(spec), fallback)
        else -> fallback
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val w = width.toFloat()
        val r = h / 2f
        rect.set(0f, 0f, w, h)
        trackPaint.color = if (checkedState) ON else OFF
        canvas.drawRoundRect(rect, r, r, trackPaint)

        val radius = r - dp(2)
        val cx = if (checkedState) w - r else r
        canvas.drawCircle(cx, r + dp(1), radius, shadowPaint)
        canvas.drawCircle(cx, r, radius, thumbPaint)

        // The brand mark sits in the free half of the track, clipped so it can never spill out.
        val save = canvas.save()
        canvas.clipRect(0f, 0f, w, h)
        markPaint.textSize = h * 0.26f
        markPaint.alpha = if (checkedState) 220 else 150
        val freeCentre = if (checkedState) r + (w - 2f * r) / 2f else w - r - (w - 2f * r) / 2f
        val markY = r - (markPaint.descent() + markPaint.ascent()) / 2f
        canvas.drawText("303", freeCentre, markY, markPaint)
        canvas.restoreToCount(save)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isPressed = true
                return true
            }

            MotionEvent.ACTION_UP -> {
                isPressed = false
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
        applyChecked(!checkedState, true)
        return true
    }

    private companion object {
        val ON: Int = 0xFFD9A441.toInt()
        val OFF: Int = 0x26FFFFFF.toInt()
    }
}
