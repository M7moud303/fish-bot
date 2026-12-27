package com.fishbot.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout

/**
 * One field from the top edge to the bottom edge, and the two faded edges, from one place.
 *
 * Before this, two objects each installed their own insets listener on the same page and each
 * called setPadding on the same view, so whichever ran last wiped the other's padding. Now there is
 * one listener, it runs once per inset change, it adds the insets on top of the padding the page
 * already had, and it does the haze strips in the same pass.
 *
 * His locked numbers stay: the top strip is systemBars.top + 36dp, #E6000000 to #99000000 at 45% to
 * nothing; the bottom strip is systemBars.bottom + 40dp and mirrors it.
 */
object EdgeToEdge {

    /** Off for one bisect run at a time, to find what the deck's first layout hangs on. */
    @JvmField
    var enabled: Boolean = true

    // Longer than before: the ramp needs room to reach nothing, or the band ends in a line.
    private const val TOP_EXTRA_DP = 104
    private const val BOTTOM_EXTRA_DP = 44
    /**
     * The air this adds under the status strip, on top of the inset itself.
     *
     * Public because a page that pads its own content has to know how much has already been added,
     * or it counts the strip twice: the gallery's grid did, and the gap above «النهاردة» was the
     * strip, this, and the band all measured into the same space.
     */
    const val CONTENT_TOP_DP = 12
    private const val CONTENT_BOTTOM_DP = 24
    private const val TOP_MID = 0.45f
    private const val BOTTOM_MID = 0.55f

    /** Bars transparent, page behind them, haze strips at both edges, one insets listener. */
    fun setup(activity: Activity, scroll: View, topBand: Boolean = true, bottomBand: Boolean = true) {
        if (!enabled) return
        val window = activity.window
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // The system's own scrim behind the navigation bar would draw a band over the field.
            window.isNavigationBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            // 0 clears the light-appearance flags: this app is black, so the bar icons stay light.
            window.insetsController?.setSystemBarsAppearance(
                0,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            )
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }

        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        // The strips have to sit above the page, so the page needs a frame around it. An existing
        // frame is reused rather than wrapped again.
        val frame = (scroll.parent as? FrameLayout) ?: run {
            val parent = scroll.parent as? ViewGroup ?: return
            val index = parent.indexOfChild(scroll)
            val params = scroll.layoutParams
            parent.removeViewAt(index)
            val created = FrameLayout(activity)
            created.addView(
                scroll,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            parent.addView(created, index, params)
            created
        }

        // A page whose first element sits under the top edge has nothing there to blur: on
        // settings that is the 303 card, so the top band is dropped rather than left doing nothing.
        val top = EdgeFogView(activity, topEdge = true).apply { contentSource = scroll }
        val bottom = EdgeFogView(activity, topEdge = false).apply { contentSource = scroll }
        if (topBand) {
            frame.addView(
                top,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(TOP_EXTRA_DP)).apply {
                    gravity = android.view.Gravity.TOP
                }
            )
        }
        // One fog per edge, one owner. Home graduates into black at the screen's bottom edge with
        // its own band, so this one is skipped there rather than stacked on top of it: two depths
        // of two materials over the same pixels read as a black bar, not a fade.
        if (bottomBand) {
            frame.addView(
                bottom,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(BOTTOM_EXTRA_DP)).apply {
                    gravity = android.view.Gravity.BOTTOM
                }
            )
        }

        // Direct, no reflection: the page keeps drawing behind the strips instead of being cut at
        // the padding edge. The setter that is public API lives on ViewGroup - on View it is hidden
        // from the SDK, which is why the old reflection call never had anything to call.
        (scroll as? ViewGroup)?.clipToPadding = false

        // The padding the page had before any inset was applied, so the insets are added on top of
        // it and never on top of themselves.
        val baseLeft = scroll.paddingLeft
        val baseTop = scroll.paddingTop
        val baseRight = scroll.paddingRight
        val baseBottom = scroll.paddingBottom

        frame.setOnApplyWindowInsetsListener { _, insets ->
            val topInset: Int
            val bottomInset: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val system = insets.getInsets(WindowInsets.Type.systemBars())
                // A cutout can reach deeper than the status bar, so the deeper of the two wins.
                val cutout = insets.getInsets(WindowInsets.Type.displayCutout()).top
                val ime = insets.getInsets(WindowInsets.Type.ime()).bottom
                topInset = maxOf(system.top, cutout)
                // A keyboard covers the navigation bar area; the page must not sit under it.
                bottomInset = maxOf(system.bottom, ime)
            } else {
                @Suppress("DEPRECATION")
                topInset = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottomInset = insets.systemWindowInsetBottom
            }
            // Only a band that was added has layout params: with bottomBand off the view was never
            // attached, and casting its null params threw on every inset pass.
            if (topBand) (top.layoutParams as? FrameLayout.LayoutParams)?.let {
                top.layoutParams = it.apply { height = topInset + dp(TOP_EXTRA_DP) }
            }
            if (bottomBand) (bottom.layoutParams as? FrameLayout.LayoutParams)?.let {
                bottom.layoutParams = it.apply { height = bottomInset + dp(BOTTOM_EXTRA_DP) }
            }
            top.requestLayout()
            bottom.requestLayout()
            scroll.setPadding(
                baseLeft,
                baseTop + topInset + dp(CONTENT_TOP_DP),
                baseRight,
                baseBottom + bottomInset + dp(CONTENT_BOTTOM_DP)
            )
            insets
        }
        frame.requestApplyInsets()
        top.bringToFront()
        bottom.bringToFront()

        // The fog is the page under it, blurred: it is refreshed when the page stops moving and
        // holds the last true frame while it moves.
        fun refreshFog() {
            top.postDelayed({ top.refresh(activity) }, 120L)
            bottom.postDelayed({ bottom.refresh(activity) }, 120L)
        }
        scroll.viewTreeObserver.addOnScrollChangedListener { refreshFog() }
        frame.post { refreshFog() }
        frame.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> refreshFog() }
    }

    /**
     * One edge: a strip of lifted mist that fades out toward the content, at his stop positions.
     *
     * Drawn by hand rather than with a GradientDrawable, because GradientDrawable only takes stop
     * positions from API 29 and this app runs below that. The gradient is built once per height.
     */
    private class HazeView(activity: Activity, private val topEdge: Boolean) : View(activity) {

        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private var builtForH = -1

        init {
            isClickable = false
            isFocusable = false
        }

        override fun onDraw(canvas: android.graphics.Canvas) {
            val h = height.toFloat()
            if (h <= 0f) return
            if (builtForH != height) {
                builtForH = height
                // A lifted mist, not a black band: on a page this close to black a dark strip
                // cannot read as fog at all. #1A1A22 at 80% at the very edge, gone by the inner end.
                // The mist is the page's own colour: a night wash over a light page is a dark
                // band, which is what this was in daylight.
                val mist = if (Surface.day) 0xF3F4F6 else 0x1A1A22
                val near = (0xCC shl 24) or mist
                val far = (0x66 shl 24) or mist
                val colors = if (topEdge) {
                    intArrayOf(near, far, Color.TRANSPARENT)
                } else {
                    intArrayOf(Color.TRANSPARENT, far, near)
                }
                paint.shader = android.graphics.LinearGradient(
                    0f, 0f, 0f, h,
                    colors,
                    floatArrayOf(0f, if (topEdge) TOP_MID else 1f - BOTTOM_MID, 1f),
                    android.graphics.Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), h, paint)
        }
    }

    private fun haze(activity: Activity, topEdge: Boolean): View = HazeView(activity, topEdge)
}
