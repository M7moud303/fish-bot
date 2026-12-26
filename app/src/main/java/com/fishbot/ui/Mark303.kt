package com.fishbot.ui

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The 303 mark, once, for every page.
 *
 * One rounded rectangle of water glass with the digits sitting crisp above it: the same height, the
 * same radius, the same tint and the same type wherever it appears. Home wears it as the capture
 * control; the settings page wears the same rectangle as the page's mark. A page that shows a
 * bigger, gold, differently-shaped 303 is what made the two screens read as two apps.
 */
object Mark303 {

    /** The digits, the radius and the height: the numbers every use of the mark shares. */
    // One step down from 24/64: he asked for the mark on home to be smaller, and every page wears
    // the same mark, so the whole family comes down together rather than one screen drifting.
    const val WORD_SP = 18f

    /** The digits when the mark is a full-width card rather than a small badge. */
    const val CARD_WORD_SP = 24f
    /** The row radius, read from the rows themselves so the mark cannot drift away from them. */
    const val RADIUS_DP = Surface.ROW_RADIUS_DP
    const val HEIGHT_DP = 48

    /** Padding around the digits, and the space the stop mark always reserves beside them. */
    const val SIDE_DP = 28
    const val STOP_DP = 18

    /** One glass layer of the mark, in the mark's own gold. Frosted, never saturated. */
    fun glassLayer(activity: Activity, density: Float): FrostSurface {
        // THICK, not REGULAR: at the card's size the lighter frost read as grey glass rather than
        // gold, because a 42-alpha tint over a black field is barely gold at all.
        val surface = Glass.surface(
            activity,
            FrostLevel.THICK,
            RADIUS_DP * density,
            activity.getColor(dev.glasskit.R.color.gold_icon)
        )
        Glass.applyFrost(surface, FrostLevel.THICK, 1.0f)
        return surface
    }

    /**
     * The mark as a card: full width, gold glass, floating.
     *
     * Same stack as every other card in the app - the frosted gold surface at the row radius, a
     * second layer so a state colour can cross-fade, the digits above - and the same height as every
     * other card. Elevation lifts it off the page so it reads as floating rather than as one more row.
     */
    fun banner(activity: Activity, scrollHost: android.view.View? = null): FrameLayout {
        val density = activity.resources.displayMetrics.density
        val box = FrameLayout(activity)
        // The same glass home wears: a real blur of what is behind the card, with the gold light
        // laid over the blur. Opaque metal was the wrong answer - he wants glass with a high
        // proportion of real blur, and the same card on both pages.
        CardBlur.install(activity, box, scrollHost)
        // The same float as home's card: the shadow is drawn outside the card, so the blur clip is
        // released and the outline is the card's own corner.
        // Clip to the card's own corner: the blurred body is a rectangle, and with the clip
        // released it filled the corner the plate's curve cuts away - a dark wedge at each of the
        // four corners on the one background colour.
        box.clipToOutline = true
        // The card's region swallows every touch that lands on it, so a tap on the mark can never
        // reach the row underneath. It draws nothing: clickable is what makes a view take touches,
        // and this one has no work to do. The digits and anything else inside it are added above it
        // and keep their own taps.
        // clickable alone is what takes the touch: View.onTouchEvent returns true for a clickable
        // view whether or not a listener is attached, so the empty listener that used to sit here
        // was never what swallowed the tap.
        box.isClickable = true
        // No elevation: its shadow is black, and on the one background colour it showed outside
        // the card's curve as a dark wedge at each of the four corners. The page's haze is what
        // gives the card its depth now.
        box.elevation = 0f
        box.addView(
            TextView(activity).apply {
                text = "303"
                // The numeral is the ink on the gold: cream in the night card, #3A2C0E in daylight,
                // where cream on gold reads as a highlight rather than as a number.
                setTextColor(
                    if (Theme.isDay(activity)) 0xFF3A2C0E.toInt() else 0xFFF7E3AE.toInt()
                )
                // The home badge's digits, value for value, including the tight shadow that keeps
                // them above the metal instead of in it.
                setShadowLayer(2.5f * density, 0f, 1f * density, 0xCC000000.toInt())
                textSize = CARD_WORD_SP
                letterSpacing = 0.02f
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                layoutParams = FrameLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            }
        )
        // The card is a slab: its face is half a thickness above the view's centre, so the digits
        // move up by that half thickness and sit on the face instead of on the slab.
        (box.getChildAt(box.childCount - 1) as? TextView)
            ?.translationY = -GoldPlate.contentShiftPx(density)
        box.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            (Rows.HEIGHT_DP * density).toInt()
        ).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            marginStart = (16 * density).toInt()
            marginEnd = (16 * density).toInt()
        }
        return box
    }

    /** The digits. */
    fun wordmark(activity: Activity): TextView = TextView(activity).apply {
        text = "303"
        // The home badge's digits, value for value: the mark's own 24sp, bold, in its gold.
        setTextColor(activity.getColor(dev.glasskit.R.color.gold_light))
        textSize = WORD_SP
        setTypeface(typeface, Typeface.BOLD)
        letterSpacing = 0.02f
        gravity = Gravity.CENTER
        layoutParams = FrameLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        )
    }

    /**
     * The mark as a page shows it, with nothing to press. [glass] false gives it the row material
     * instead of the frosted gold: on a page where every row is a row, the mark is a row too.
     */
    fun badge(activity: Activity, glass: Boolean = true): FrameLayout {
        val density = activity.resources.displayMetrics.density
        val mark = wordmark(activity)
        mark.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val badge = FrameLayout(activity)
        if (glass) {
            // Exactly the home badge's stack: two GlassView layers at the mark's radius, so the
            // state colour can cross-fade between them, and the digits above.
            val lp = FrameLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT
            )
            badge.addView(GlassView(activity, RADIUS_DP).apply { layoutParams = lp })
            badge.addView(GlassView(activity, RADIUS_DP).apply { layoutParams = lp; alpha = 0f })
        } else {
            badge.background = Surface.card(activity)
        }
        badge.addView(mark)
        badge.layoutParams = LinearLayout.LayoutParams(
            mark.measuredWidth + ((SIDE_DP + STOP_DP) * density).toInt(),
            (HEIGHT_DP * density).toInt()
        ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        return badge
    }
}
