package com.fishbot.ui

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

/**
 * The fog around a floating card.
 *
 * A drawable cannot paint outside its own bounds, so the ring around the card cannot come from the
 * card itself: this is a sibling view behind it, larger by the ring's width on every side, drawing
 * a blurred dark shape exactly the card's size. The card covers the middle of it, so what is left
 * is a soft fall-off on all four sides and a face that stays clean.
 */
object CardHalo {

    /** How far the fog reaches outside the card, in dp. */
    const val REACH_DP = 16f

    fun install(card: View, haloPx: Float = 16f) {
        val parent = card.parent as? ViewGroup ?: return
        if (parent.findViewWithTag<View>("card-halo") != null && card.tag == "card-halo-host") return
        val density = card.resources.displayMetrics.density
        val reach = haloPx * density
        val index = parent.indexOfChild(card)
        val halo = Halo(card.context, reach, density)
        halo.tag = "card-halo"
        val lp = card.layoutParams
        val haloLp: ViewGroup.LayoutParams = when (lp) {
            is LinearLayout.LayoutParams -> LinearLayout.LayoutParams(lp.width, lp.height).apply {
                gravity = lp.gravity
                topMargin = lp.topMargin - reach.toInt()
                bottomMargin = lp.bottomMargin - reach.toInt()
                marginStart = lp.marginStart - reach.toInt()
                marginEnd = lp.marginEnd - reach.toInt()
            }
            is ViewGroup.MarginLayoutParams -> ViewGroup.MarginLayoutParams(lp.width, lp.height).apply {
                topMargin = lp.topMargin - reach.toInt()
                bottomMargin = lp.bottomMargin - reach.toInt()
                marginStart = lp.marginStart - reach.toInt()
                marginEnd = lp.marginEnd - reach.toInt()
            }
            else -> ViewGroup.LayoutParams(lp.width, lp.height)
        }
        halo.layoutParams = haloLp
        halo.elevation = 0f
        parent.addView(halo, index, haloLp)
        card.tag = "card-halo-host"
    }

    private class Halo(context: Context, private val reach: Float, private val density: Float) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private val rect = RectF()

        init {
            paint.color = 0xB31A1A24.toInt()
            paint.maskFilter = BlurMaskFilter(reach * 0.75f, BlurMaskFilter.Blur.NORMAL)
            isClickable = false
            isFocusable = false
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            // The shape is exactly the card: the ring is what the blur leaves outside it.
            rect.set(reach, reach, w - reach, h - reach)
            // The halo has to be the card's own shape. At a smaller radius its corners sat
            // outside the card's curve and read as a dark wedge at each of the four corners.
            val shorter = Math.min(rect.width(), rect.height())
            val r = Math.min(Surface.ROW_RADIUS_DP * density, shorter / 2f)
            path.reset()
            path.addRoundRect(rect, r, r, Path.Direction.CW)
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawPath(path, paint)
        }
    }
}
