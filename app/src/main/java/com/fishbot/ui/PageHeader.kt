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
class GoldBand(context: Context) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var builtFor = -1
    private var haze: Shader? = null
    private var core: Shader? = null

    /** The light: a wide, soft, warm pool sitting above the top edge and spilling down. */
    private fun build(w: Int, h: Int) {
        val reach = h.coerceAtLeast(1).toFloat()
        // Two passes: the haze that colours the whole band, and a warmer core behind the title.
        // One radial alone read as a grey smear at the top of the page rather than his band.
        haze = android.graphics.LinearGradient(
            0f, 0f, 0f, reach,
            intArrayOf(HAZE_TOP, HAZE_MID, Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        core = RadialGradient(
            w / 2f,
            -reach * 0.15f,
            reach * 1.45f,
            intArrayOf(CORE, Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        builtFor = w * 100000 + h
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        if (builtFor != w * 100000 + h) build(w, h)
        paint.shader = haze
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = core
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }

    private companion object {
        /** The gold of his frames: a warm olive when it is this dim, not a yellow. */
        const val HAZE_TOP = 0xA37E6A28.toInt()
        const val HAZE_MID = 0x4D6E5C22
        const val CORE = 0x66C8A24A
    }
}

/**
 * The header every page over home wears: the band, the back button on the right, the page's own
 * action on the left at the same height, the title centred, and one grey line under it.
 *
 * His rule, and it is why the action is here rather than floating: «زرار المعرض ف نفس مستوي الزرار
 * فوق عالشمال» - the page's control belongs on the same level as the back button, on the other
 * edge. Nothing hangs over the content.
 */
object PageHeader {

    /** How tall the band is: it must die out before the first card, or it reads as a coloured card. */
    const val BAND_DP = 200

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

        val header = FrameLayout(context)
        header.addView(GoldBand(context), FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, dp(BAND_DP)
        ).apply { gravity = Gravity.TOP })

        if (onBack != null) header.addView(FloatingBack.button(context, onBack))

        if (action != null) {
            header.addView(TextView(context).apply {
                text = action.first
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                setTextColor(GOLD_TEXT)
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
        setTextColor(GOLD_TEXT)
        // His frames put the label on the right edge. Gravity alone did not: the column it is added
        // to is laid out left to right, so END was the left edge. The label says its own direction.
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        gravity = Gravity.START
        textDirection = View.TEXT_DIRECTION_RTL
        setPadding(0, (14 * context.resources.displayMetrics.density).toInt(), 0, 0)
    }

    /** His gold, on text: warm and a little dim, the same family as the band. */
    const val GOLD_TEXT = 0xFFC8A94B.toInt()
}
