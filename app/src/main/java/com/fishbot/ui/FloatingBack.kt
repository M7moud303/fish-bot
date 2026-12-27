package com.fishbot.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView

/**
 * The one floating back button.
 *
 * «وحد الزرار العايم ف مكان واحد ف التطبيق كله»: every sub-page uses this and nothing else, so
 * there is one set of numbers for its place, its size and its material instead of one per page.
 *
 * Material: «عائم مجسم مبلور صفر تعتيم» - floating, embossed, glass-blurred, with no darkening tint
 * at all. The fill is fully transparent; the rim above catches the light, the rim below goes dark,
 * and the specular band across the upper third is what makes it read as a piece rather than an
 * outline.
 */
object FloatingBack {

    /** The one set of values. A page that wants a different button is a page that is wrong. */
    const val SIZE_DP = 44
    const val MARGIN_START_DP = 18
    const val MARGIN_TOP_DP = 24

    /**
     * The button's body: the app's locked card material at button scale.
     *
     * It was a rim with no fill, which read as a drawn circle on the page rather than as a control
     * standing on it. It now wears the same four parts every card wears - the lit top ramp, the
     * specular, a 3dp side along its bottom edge and a brighter top rim - at the button's own
     * radius, which for a 44dp box is a circle. No capture and no blur: it is the body only.
     */
    fun background(context: Context) = FrostCard(
        SlabFace(context.resources.displayMetrics.density, SIZE_DP / 2f),
        (SIZE_DP / 2f) * context.resources.displayMetrics.density
    )

    /**
     * A glass panel with no darkening tint: the same body and rims as the button, at the card's
     * radius. «الكروت جلاس بلور مجسمه نسبه تعتيم صفر» - the blur and the emboss carry it.
     */
    fun panel(context: Context, radiusDp: Float = Surface.ROW_RADIUS_DP) = RowDrawable(
        0x00000000,
        0x00000000,
        radiusDp * context.resources.displayMetrics.density,
        0xB3FFFFFF.toInt(),
        0x4D000000,
        context.resources.displayMetrics.density * 1.5f,
        0x2EFFFFFF,
        false,
        context.resources.displayMetrics.density,
        radiusFraction = 0f,
        maxRadiusPx = radiusDp * context.resources.displayMetrics.density
    )

    /** The tag the shell's button carries, so a page can find it and seat it inside its window. */
    const val TAG = "floating-back"

    /** The button itself, placed by [layoutParams]. */
    fun button(context: Context, onBack: () -> Unit): TextView = TextView(context).apply {
        tag = TAG
        // The chevron is drawn, not typed: the «‹» glyph carries the font's own side bearings and
        // sits high and right inside its box, so gravity CENTER still looked off-centre. A drawn
        // chevron is centred by construction, at every size the button takes.
        text = ""
        gravity = Gravity.CENTER
        // One place, whatever the page: START is the right edge in a right-to-left button, and the
        // button says so itself instead of inheriting its parent's direction. It was top-right on
        // one page and top-left on the other for exactly that reason.
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        foreground = Chevron(context)
        background = background(context)
        isClickable = true
        contentDescription = "رجوع"
        setOnClickListener { onBack() }
        layoutParams = layoutParams(context)
    }

    /**
     * The status bar's height, which a page over home has to clear.
     *
     * A page added to the window covers the bar's strip too - that is what makes the glass reach
     * the top edge - so everything floating on it starts below the bar, and every page does it the
     * same way instead of each one guessing a number.
     */
    fun statusBarInset(context: Context): Int {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else 0
    }

    fun layoutParams(context: Context): FrameLayout.LayoutParams {
        val d = context.resources.displayMetrics.density
        return FrameLayout.LayoutParams((SIZE_DP * d).toInt(), (SIZE_DP * d).toInt()).apply {
            // The physical right edge, always. START meant the right edge only where the container
            // happened to be laid out right to left; in a page whose root is left to right the same
            // button landed on the left, and the gallery's own control then sat on top of it. The
            // side he asked for is a side, not a direction.
            marginEnd = (MARGIN_START_DP * d).toInt()
            topMargin = (MARGIN_TOP_DP * d).toInt() + statusBarInset(context)
            gravity = Gravity.TOP or Gravity.RIGHT
        }
    }

    /** The chevron itself, centred in whatever box it is given. */
    private class Chevron(context: Context) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.6f * context.resources.displayMetrics.density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = 0xFFFFFFFF.toInt()
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            val cx = b.exactCenterX()
            val cy = b.exactCenterY()
            // Symmetric about the centre in both directions: the ink's own box is centred, so no
            // side bearing and no baseline can push it off.
            val armX = b.width() * 0.11f
            val armY = b.height() * 0.16f
            val path = android.graphics.Path().apply {
                moveTo(cx - armX, cy - armY)
                lineTo(cx + armX, cy)
                lineTo(cx - armX, cy + armY)
            }
            canvas.drawPath(path, paint)
        }

        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** For a button that comes from a layout: same material, same place, same size. */
    fun style(context: Context, view: TextView) {
        view.background = background(context)
        view.text = ""
        view.layoutDirection = View.LAYOUT_DIRECTION_RTL
        view.foreground = Chevron(context)
        view.setTextColor(0xFFFFFFFF.toInt())
        val old = view.layoutParams
        val lp = layoutParams(context)
        if (old is android.view.ViewGroup.MarginLayoutParams) {
            lp.width = old.width
            lp.height = old.height
            lp.marginStart = old.marginStart
            lp.topMargin = old.topMargin
        }
        view.layoutParams = lp
        view.visibility = if (Chrome.backControl) View.VISIBLE else View.GONE
    }
}
