package com.fishbot.ui

import android.app.Activity
import android.os.Build
import android.view.View

/**
 * One field from the top edge to the bottom edge, on every page: the bars are transparent, the page
 * background draws behind them, and the page is padded by the real insets so nothing hides under the
 * clock. Without this the status bar area is painted by the window and reads as a separate band.
 */
object EdgeToEdge {

    fun setup(activity: Activity, scroll: View) {
        val window = activity.window
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = window.decorView.systemUiVisibility or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        }
        val content = activity.findViewById<View>(android.R.id.content) ?: return
        content.setOnApplyWindowInsetsListener { _, insets ->
            val top: Int
            val bottom: Int
            if (Build.VERSION.SDK_INT >= 30) {
                top = insets.getInsets(
                    android.view.WindowInsets.Type.statusBars() or
                        android.view.WindowInsets.Type.displayCutout()
                ).top
                bottom = insets.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION")
                top = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottom = insets.systemWindowInsetBottom
            }
            scroll.setPadding(scroll.paddingLeft, top, scroll.paddingRight, bottom)
            insets
        }
        content.requestApplyInsets()
    }
}
