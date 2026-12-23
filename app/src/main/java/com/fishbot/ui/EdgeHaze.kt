package com.fishbot.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout

/**
 * The two edges of the screen, faded the way iOS fades them: cards slide under the top and bottom
 * bars and disappear into the black instead of being cut off.
 *
 * His locked numbers: top strip is systemBars.top + 36dp, #E6000000 at its top edge to #99000000 at
 * 45% to nothing at its bottom; bottom strip is systemBars.bottom + 40dp and mirrors it. The scroll
 * view keeps drawing behind both (clipToPadding false) and is padded by the insets plus 12dp / 24dp,
 * so content never hides under a bar.
 */
object EdgeHaze {

    private const val TOP_EXTRA_DP = 36
    private const val BOTTOM_EXTRA_DP = 40
    private const val TOP_START_DP = 72
    private const val BOTTOM_START_DP = 76

    fun apply(activity: android.app.Activity, scroll: View?) {
        if (scroll == null) return
        // The strips have to sit above the scroll, so the scroll needs a frame around it.
        val frame = (scroll.parent as? FrameLayout) ?: run {
            val parent = scroll.parent as? ViewGroup ?: return
            val index = parent.indexOfChild(scroll)
            val params = scroll.layoutParams
            parent.removeViewAt(index)
            val created = FrameLayout(activity)
            created.addView(scroll, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            parent.addView(created, index, params)
            created
        }
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val top = View(activity).apply {
            isClickable = false
            isFocusable = false
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xE6000000.toInt(), 0x99000000.toInt(), 0x00000000)
            ).apply { gradientType = GradientDrawable.LINEAR_GRADIENT }
        }
        val bottom = View(activity).apply {
            isClickable = false
            isFocusable = false
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x00000000, 0x99000000.toInt(), 0xE6000000.toInt())
            )
        }
        frame.addView(top, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(TOP_START_DP)
        ).apply { gravity = android.view.Gravity.TOP })
        frame.addView(bottom, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(BOTTOM_START_DP)
        ).apply { gravity = android.view.Gravity.BOTTOM })

        // clipToPadding false: the cards keep drawing behind the strips instead of being cut at
        // the padding edge. Called reflectively because the SDK stub this project compiles against
        // does not expose the property, while every device from API 1 has the method.
        runCatching {
            android.view.View::class.java
                .getMethod("setClipToPadding", Boolean::class.javaPrimitiveType)
                .invoke(scroll, false)
        }
        frame.setOnApplyWindowInsetsListener { _, insets ->
            val topInset: Int
            val bottomInset: Int
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                topInset = bars.top
                bottomInset = bars.bottom
            } else {
                @Suppress("DEPRECATION")
                topInset = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottomInset = insets.systemWindowInsetBottom
            }
            top.layoutParams = (top.layoutParams as FrameLayout.LayoutParams).apply {
                height = topInset + dp(TOP_EXTRA_DP)
            }
            bottom.layoutParams = (bottom.layoutParams as FrameLayout.LayoutParams).apply {
                height = bottomInset + dp(BOTTOM_EXTRA_DP)
            }
            top.requestLayout()
            bottom.requestLayout()
            scroll.setPadding(
                scroll.paddingLeft,
                topInset + dp(12),
                scroll.paddingRight,
                bottomInset + dp(24)
            )
            insets
        }
        frame.requestApplyInsets()
        // The strips sit above the content but never take a touch.
        top.bringToFront()
        bottom.bringToFront()
    }

    /** The mid stop the table asks for: 60% black at 45% (top) and 55% (bottom). */
    private fun midStops(top: Boolean): IntArray = if (top) {
        intArrayOf(0xE6000000.toInt(), 0x99000000.toInt(), Color.TRANSPARENT)
    } else {
        intArrayOf(Color.TRANSPARENT, 0x99000000.toInt(), 0xE6000000.toInt())
    }
}
