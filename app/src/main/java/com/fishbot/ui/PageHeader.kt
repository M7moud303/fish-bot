package com.fishbot.ui

import android.content.Context
import com.iosfeel.IosTypography
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The header a page over home wears: the back button on the physical right, the page's own control
 * on the physical left at the same height, the title centred with the black glow hugging the letters,
 * and one grey line under it.
 *
 * No band, no card and no colour: «الشغل دا جلاس شفاف كامل مفيهوش اي لون» - whatever shows behind the
 * page is what the page shows, so nothing here paints anything. It is not the refraction ring either;
 * that is a 2.4dp chromatic edge inside the glass and lives in [GlassBody].
 */

object PageHeader {

    /** The title's top edge: on the back button's row, not under it. */
    const val TITLE_TOP_DP = FloatingBack.MARGIN_TOP_DP

    /**
     * @param action a label and a press for the page's own control, drawn at the left edge on the
     *   back button's row. Null for a page whose only control is the way back.
     */
    fun build(
        context: Context,
        title: String,
        subtitle: String?,
        onBack: (() -> Unit)?,
        action: Pair<String, () -> Unit>? = null
    ): FrameLayout {
        val d = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        // No band. His correction: «الشغل دا جلاس شفاف كامل مفيهوش اي لون» - the warm light in his
        // reference is what is behind the glass, not a colour painted on it. A painted band is
        // exactly the colour laid on top that he ruled out, so the page has none and the glass over
        // home is the whole of its background.
        val header = FrameLayout(context)

        if (onBack != null) header.addView(FloatingBack.button(context, onBack))

        if (action != null) {
            header.addView(TextView(context).apply {
                text = action.first
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                setTextColor(LABEL_TEXT)
                gravity = Gravity.CENTER
                background = FloatingBack.background(context)
                isClickable = true
                setOnClickListener { action.second() }
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, dp(FloatingBack.SIZE_DP)
                ).apply {
                    // The physical left edge, level with the back button, which is on the physical
                    // right. END was the right edge in a left-to-right header - under the back
                    // button - so the side is named as a side, the same way the back button is.
                    leftMargin = dp(FloatingBack.MARGIN_START_DP)
                    topMargin = dp(FloatingBack.MARGIN_TOP_DP) +
                        FloatingBack.statusBarInset(context)
                    gravity = Gravity.TOP or Gravity.LEFT
                }
            })
        }

        val block = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.TOP
                topMargin = dp(TITLE_TOP_DP) + FloatingBack.statusBarInset(context)
                marginStart = dp(24)
                marginEnd = dp(24)
            }
        }
        block.addView(TextView(context).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 26f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            // The glow hugs the letters: no card, no pill, no band behind the words.
            setShadowLayer(22f, 0f, 0f, 0xE6000000.toInt())
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        })
        if (!subtitle.isNullOrBlank()) {
            block.addView(TextView(context).apply {
                text = subtitle
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                setTextColor(0xFF9AA0A6.toInt())
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, 0)
                setShadowLayer(18f, 0f, 0f, 0xE6000000.toInt())
                setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            })
        }
        header.addView(block)
        return header
    }

    /** The section label above every block: neutral, small, on the right. */
    fun section(context: Context, text: String): TextView = TextView(context).apply {
        this.text = text
        IosTypography.apply(this, IosTypography.Style.CAPTION)
        setTextColor(LABEL_TEXT)
        // His frames put the label on the right edge. Gravity alone did not: the column it is added
        // to is laid out left to right, so END was the left edge. The label says its own direction.
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        gravity = Gravity.START
        textDirection = View.TEXT_DIRECTION_RTL
        setPadding(0, (14 * context.resources.displayMetrics.density).toInt(), 0, 0)
    }

    /**
     * A section label is neutral now: white, a little held back. Any colour here would be a colour
     * the glass does not have, which is what he ruled out.
     */
    const val LABEL_TEXT = 0xFFEDEFF2.toInt()
}
