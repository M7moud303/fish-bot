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
    const val HEIGHT_DP = 60

    fun install(activity: Activity) {
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val host = root.getChildAt(0) as? FrameLayout ?: return
        if (host.findViewWithTag<View>("screen-fog-top") != null) return
        val density = activity.resources.displayMetrics.density
        val h = (HEIGHT_DP * density).toInt()
        // Four stops over 60dp: mist, not a stripe, and no visible line where it ends.
        val stops = floatArrayOf(0f, 0.35f, 0.7f, 1f)
        val top = View(activity).apply {
            tag = "screen-fog-top"
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xCC1A1A22.toInt(), 0x661A1A22, 0x1A1A1A22, 0x001A1A22)
            ).apply { gradientType = GradientDrawable.LINEAR_GRADIENT }
        }
        val bottom = View(activity).apply {
            tag = "screen-fog-bottom"
            background = GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0xCC1A1A22.toInt(), 0x661A1A22, 0x1A1A1A22, 0x001A1A22)
            )
        }
        host.addView(top, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h).apply {
            gravity = android.view.Gravity.TOP
        })
        host.addView(bottom, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h).apply {
            gravity = android.view.Gravity.BOTTOM
        })
        // The fog is paint, not a control: it must never eat the swipe he navigates with.
        for (v in listOf(top, bottom)) {
            v.isClickable = false
            v.isFocusable = false
            v.isEnabled = false
        }
        top.elevation = 0f
        bottom.elevation = 0f
        // Nothing under the bands can be pressed through them: they are only paint.
    }
}
