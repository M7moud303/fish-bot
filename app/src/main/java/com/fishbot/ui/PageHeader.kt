package com.fishbot.ui

import android.content.Context
import com.iosfeel.IosTypography
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The band of warm light at the top of a page, and the header that stands on it.
 *
 * He sent three screens of his own: on every one of them the page is near black, and behind the
 * title a warm gold light comes up from the top edge and dies out before the content starts. That
 * band is the thing that makes the three read as one app, so it is one element here and every page
 * asks for it - it is not a picture and it is not the refraction ring, which is a 2.4dp chromatic
 * edge on the inside of the glass and lives in [GlassBody].
 *
 * Nothing about it is content: it carries no words, it does not scroll with the page, and it is
 * drawn under the floating title. A page that shows it and a page that does not is the only
 * difference between the two headers.
 */
/**
 * The header every page over home wears: the band, the back button on the right, the page's own
 * action on the left at the same height, the title centred, and one grey line under it.
 *
 * His rule, and it is why the action is here rather than floating: «زرار المعرض ف نفس مستوي الزرار
 * فوق عالشمال» - the page's control belongs on the same level as the back button, on the other
 * edge. Nothing hangs over the content.
 */
object PageHeader {

    /** Where the title block starts: below the back button, which is the page's top row. */
    /**
     * The title's top edge: level with the back button's, not under it. His frames put «حدث 1» on
     * the same row as the circle, inside the gold pool; the first frame had it below the pool with
     * the light already gone, which he caught.
     */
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
                    // The left edge, level with the back button, mirrored from it on purpose.
                    marginEnd = dp(FloatingBack.MARGIN_START_DP)
                    topMargin = dp(FloatingBack.MARGIN_TOP_DP) +
                        FloatingBack.statusBarInset(context)
                    gravity = Gravity.TOP or Gravity.END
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

    /** The section label his frames put above every block: gold, small, on the right. */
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
