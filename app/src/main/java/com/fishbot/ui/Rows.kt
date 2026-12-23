package com.fishbot.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.iosfeel.IosTypography
import com.iosfeel.IosTypography.Style
import dev.glasskit.GlassSwitch

/**
 * The one row, from his reference: a dark card with a thin rim, the mark's icon at the start, the
 * label, and the control at the other end. No gold on the row - gold stays inside the 303 mark.
 *
 * Every switch in the app is the same [GlassSwitch], which owns its own size, so two rows can never
 * show two different toggles.
 */
object Rows {

    const val HEIGHT_DP = 64
    const val ICON_DP = 26

    /** The card every row sits on. */
    fun shell(context: Context, topMarginDp: Int = 10): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        background = Surface.row(context)
        val d = context.resources.displayMetrics.density
        setPadding((16 * d).toInt(), 0, (16 * d).toInt(), 0)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (HEIGHT_DP * d).toInt()
        ).apply { this.topMargin = (topMarginDp * d).toInt() }
    }

    /** The label column: a title, and a line under it when there is one. */
    fun labels(context: Context, title: String, subtitle: String?): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = (14 * context.resources.displayMetrics.density).toInt()
            }
            addView(TextView(context).apply {
                text = title
                setTextColor(context.getColor(dev.glasskit.R.color.label))
                IosTypography.apply(this, Style.BODY)
            })
            if (!subtitle.isNullOrBlank()) addView(TextView(context).apply {
                text = subtitle
                setTextColor(context.getColor(dev.glasskit.R.color.secondary))
                IosTypography.apply(this, Style.CAPTION)
            })
        }

    /** A row that does something: icon, label, and nothing else - the whole row is the control. */
    fun action(context: Context, label: String, subtitle: String? = null, topMarginDp: Int = 10, onClick: () -> Unit): LinearLayout =
        shell(context, topMarginDp).apply {
            addView(Icon(context))
            addView(labels(context, label, subtitle))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            }
            com.iosfeel.IosMotion.applyPressEffect(this)
        }

    /** A row that holds a switch: icon, label, and the 303 switch at the other end. */
    fun toggle(
        context: Context,
        title: String,
        subtitle: String? = null,
        checked: Boolean,
        topMarginDp: Int = 10,
        onChange: (Boolean) -> Unit
    ): LinearLayout = shell(context, topMarginDp).apply {
        addView(Icon(context))
        addView(labels(context, title, subtitle))
        addView(GlassSwitch(context).apply {
            isChecked = checked
            onCheckedChange(onChange)
        })
    }

    /** The row's mark: a ring with a dot in it, the same on every row. */
    class Icon(context: Context) : View(context) {
        private val d = resources.displayMetrics.density
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * d
            color = 0xD9FFFFFF.toInt()
        }
        private val core = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF2FFFFFF.toInt() }

        init {
            layoutParams = LinearLayout.LayoutParams((ICON_DP * d).toInt(), (ICON_DP * d).toInt())
        }

        override fun onDraw(canvas: Canvas) {
            val r = minOf(width, height) / 2f
            canvas.drawCircle(width / 2f, height / 2f, r - 1.5f * d, ring)
            canvas.drawCircle(width / 2f, height / 2f, r * 0.34f, core)
        }
    }
}
