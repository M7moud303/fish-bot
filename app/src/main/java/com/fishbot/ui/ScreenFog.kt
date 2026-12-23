package com.fishbot.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

/**
 * The fog at the screen's own edges.
 *
 * Two fixed bands, one at the top edge and one at the bottom, that belong to the window rather than
 * to the page: they do not scroll, they do not move with anything under them, and content passes
 * beneath them. He asked for the fog to be part of the frame, so it is added to the activity's
 * content view, not to the page.
 */
object ScreenFog {

    /** How tall each band is. */
    const val HEIGHT_DP = 44

    fun install(activity: Activity) {
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val host = root.getChildAt(0) as? FrameLayout ?: return
        if (host.findViewWithTag<View>("screen-fog-top") != null) return
        val density = activity.resources.displayMetrics.density
        val h = (HEIGHT_DP * density).toInt()
        val top = View(activity).apply {
            tag = "screen-fog-top"
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xF20E0E14.toInt(), 0x9914141C.toInt(), 0x0014141C)
            )
        }
        val bottom = View(activity).apply {
            tag = "screen-fog-bottom"
            background = GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0xF20E0E14.toInt(), 0x9914141C.toInt(), 0x0014141C)
            )
        }
        host.addView(top, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h).apply {
            gravity = android.view.Gravity.TOP
        })
        host.addView(bottom, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h).apply {
            gravity = android.view.Gravity.BOTTOM
        })
        top.isClickable = false
        bottom.isClickable = false
        top.elevation = 0f
        bottom.elevation = 0f
        // Nothing under the bands can be pressed through them: they are only paint.
        top.background?.setAlpha(255)
    }
}
