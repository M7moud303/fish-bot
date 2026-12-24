package com.fishbot.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.util.AttributeSet
import android.widget.ScrollView

/**
 * A list whose top edge is cut with the card's own curve.
 *
 * The list starts at the pinned card's bottom edge. A rectangular boundary there squares off the
 * corners of whatever row sits at the top, and of every row that scrolls up under it - which is the
 * notch he circled. The clip belongs to the boundary, not to the rows and not to the fog, so it is
 * here: the same radius as the card, held on every frame, not only at rest.
 */
class RoundedTopScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ScrollView(context, attrs) {

    /** How far in from each side the cut starts: the card's own margin, in pixels. */
    var topInsetPx: Float = 0f

    /** The radius of the cut, in pixels. Zero means a plain rectangle. */
    var topRadiusPx: Float = 0f
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val clip = Path()

    override fun dispatchDraw(canvas: Canvas) {
        val r = topRadiusPx
        if (r <= 0f || width == 0) {
            super.dispatchDraw(canvas)
            return
        }
        val save = canvas.save()
        clip.reset()
        // The cut follows the card: inset by the card's own margin, radius equal to the card's, and
        // then out to the full width below the curve so nothing in the gutters is clipped away
        // further down. Only the top: the bottom of the list runs to the screen edge.
        val w = width.toFloat()
        val h = height.toFloat()
        val inset = topInsetPx.coerceIn(0f, w / 4f)
        val rr = r.coerceAtMost(h / 2f)
        clip.moveTo(inset, rr)
        clip.quadTo(inset, 0f, inset + rr, 0f)
        clip.lineTo(w - inset - rr, 0f)
        clip.quadTo(w - inset, 0f, w - inset, rr)
        clip.lineTo(w, rr)
        clip.lineTo(w, h)
        clip.lineTo(0f, h)
        clip.lineTo(0f, rr)
        clip.close()
        canvas.clipPath(clip)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(save)
    }
}
