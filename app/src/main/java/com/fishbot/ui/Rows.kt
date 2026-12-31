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

    /**
     * The one gap between two cards, on every screen: 8dp, no exceptions.
     *
     * It was 12, and the card it separated was 84dp tall, so a page of five rows was 480dp of card and
     * 60dp of air before a single word was read - which is what he meant by the cards being too large.
     */
    const val GAP_DP = 8

    /** One height for every card in the app: rows, the KPI tiles and the events bar. */
    const val HEIGHT_DP = 56
    const val ICON_DP = 26

    /** The card every row sits on. */
    fun shell(context: Context, topMarginDp: Int = GAP_DP): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        background = Surface.row(context)
        val d = context.resources.displayMetrics.density
        // HEIGHT_DP is the floor, not a fixed box: the row grows with its text, so a second line and
        // a larger system font scale are accommodated instead of being cut off at the bottom.
        setPadding((16 * d).toInt(), (8 * d).toInt(), (16 * d).toInt(), (8 * d).toInt())
        // 56dp is the floor for a full-width card, never a cap: a card shorter than the reference
        // is raised to it, and a card that needs more room (a longer label, a bigger font scale)
        // grows instead of being clipped or squeezed. Nothing is ever shrunk to fit.
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            this.topMargin = (topMarginDp * d).toInt()
            minimumHeight = (HEIGHT_DP * d).toInt()
        }
    }

    /**
     * The line a page says when the object it draws has nothing in it yet.
     *
     * One builder, because these were written by hand on every page and drifted: the same sentence about an
     * empty list was «muted» on one page and a raw 0xFF7E7E86 on another, and the raw one was not a token at
     * all. Colour is `secondary` everywhere - a line about an absence is not a label - and it is clickable only
     * where the press is the fix, so a line that just explains something is not a target that does nothing.
     */
    fun emptyLine(context: Context, text: String, onClick: (() -> Unit)? = null): TextView =
        TextView(context).apply {
            this.text = text
            setTextColor(context.getColor(dev.glasskit.R.color.secondary))
            IosTypography.apply(this, Style.CAPTION)
            setPadding((4 * context.resources.displayMetrics.density).toInt(),
                (10 * context.resources.displayMetrics.density).toInt(),
                (4 * context.resources.displayMetrics.density).toInt(),
                (2 * context.resources.displayMetrics.density).toInt())
            if (onClick != null) {
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            }
        }

    /**
     * The sentence a page says while it is still reading: the object's own name, in one place.
     *
     * The tree called the same list «الأحداث» on one page and «الصفوف» on another, so the same wait read as two
     * different waits. The name is the object's, not the page's.
     */
    fun loadingText(name: String): String = "بحمّل $name…"

    /** [loadingText] as the line itself, for a page that has no builder of its own. */
    fun loadingLine(context: Context, name: String): TextView = emptyLine(context, loadingText(name))

    /** The label column: a title, and a line under it when there is one. */
    fun labels(context: Context, title: String, subtitle: String?): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = (14 * context.resources.displayMetrics.density).toInt()
            }
            // A row title is a headline, not body copy: at 15sp the labels sat under the
            // subtitles' own weight on a phone held at arm's length.
            addView(TextView(context).apply {
                text = title
                setTextColor(context.getColor(dev.glasskit.R.color.label))
                IosTypography.apply(this, Style.HEADLINE)
            })
            if (!subtitle.isNullOrBlank()) addView(TextView(context).apply {
                text = subtitle
                // 65% white at 12sp was the dimmest text on the page; the same hue at 84% reads.
                setTextColor(context.getColor(dev.glasskit.R.color.secondary_strong))
                IosTypography.apply(this, Style.CAPTION)
                setPadding(0, (2 * context.resources.displayMetrics.density).toInt(), 0, 0)
            })
        }

    /**
     * A row inside a card: the same tap and the same words, with no card material of its own.
     *
     * A card inside a card reads as two objects where there is one, and the audit's nesting pass is that
     * sentence in five places. The row keeps its height and its gap; what it gives up is the body, the rim
     * and the side padding, because the card around it already has all three.
     */
    fun plain(context: Context, label: String, subtitle: String? = null, topMarginDp: Int = GAP_DP, onClick: () -> Unit): LinearLayout =
        shell(context, topMarginDp).apply {
            background = null
            val d = context.resources.displayMetrics.density
            setPadding(0, (8 * d).toInt(), 0, (8 * d).toInt())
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

    /** A row that does something: icon, label, and nothing else - the whole row is the control. */
    fun action(context: Context, label: String, subtitle: String? = null, topMarginDp: Int = GAP_DP, onClick: () -> Unit): LinearLayout =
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

    /**
     * The one gold row: the action the page exists for, in the gold his own icon is made of. Dark
     * text on the gold, because a gold that carries white text is a gold nobody can read.
     */
    fun gold(
        context: Context,
        label: String,
        subtitle: String? = null,
        topMarginDp: Int = GAP_DP,
        onClick: () -> Unit
    ): LinearLayout = shell(context, topMarginDp).apply {
        background = Surface.button(context)
        addView(Icon(context, dark = true))
        val column = labels(context, label, subtitle)
        // The label column is built for a dark card; on gold it is inverted here, in one place.
        for (i in 0 until column.childCount) {
            (column.getChildAt(i) as? TextView)?.setTextColor(0xF214100A.toInt())
        }
        addView(column)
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
        topMarginDp: Int = GAP_DP,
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
    class Icon(context: Context, dark: Boolean = false) : View(context) {
        private val d = resources.displayMetrics.density
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * d
            // Daylight is the `dark` case: a white ring is nothing on a white card, and that is
            // what made the state mark on every permission row vanish when the cards turned.
            color = if (dark || Surface.day) 0x9914100A.toInt() else 0xD9FFFFFF.toInt()
        }
        private val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (dark || Surface.day) 0xCC14100A.toInt() else 0xF2FFFFFF.toInt()
        }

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
