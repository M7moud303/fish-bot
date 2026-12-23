package com.fishbot.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.Outline
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout

/**
 * The page arriving over the one underneath, inside this window.
 *
 * The window is transparent (Theme.FishBot.Pushed), so the page that pushed this one stays drawn
 * behind it for the whole move: no black frame, and nothing to animate two windows against each
 * other. Everything here is driven by one progress value from [PageMotion], which is the same model
 * the interactive back uses - so the drag and the animation cannot disagree.
 */
object PageEnter {

    /** The spec's open beat, and the same number the drag finishes over. */
    const val MS = 340L

    fun install(activity: Activity, page: View) {
        if (!PageTransition.enabled) return
        // The host has to be able to stack the scrim under the page. If the page's parent is not a
        // frame, wrap it in one - otherwise the whole move silently does nothing, which is exactly
        // what "same as before" looks like on a phone.
        val parent = page.parent as? FrameLayout ?: run {
            val original = page.parent as? android.view.ViewGroup ?: return
            val index = original.indexOfChild(page)
            val params = page.layoutParams
            original.removeViewAt(index)
            val frame = FrameLayout(activity)
            frame.addView(page, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            ))
            original.addView(frame, index, params)
            frame
        }
        val density = activity.resources.displayMetrics.density

        // The scrim sits behind the page and in front of whatever is under the window: it is what
        // dims the old page as the new one arrives.
        val scrim = View(activity).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
            isClickable = false
        }
        val index = parent.indexOfChild(page)
        parent.addView(scrim, index, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

        // Rounded leading corners while it travels, square once it is at rest.
        var progress = 0f
        page.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val radius = PageMotion.leadingRadius(progress, density).toInt()
                outline.setRoundRect(0, 0, view.width, view.height, radius.toFloat())
            }
        }
        page.clipToOutline = true

        val width = activity.resources.displayMetrics.widthPixels.toFloat()
        fun apply(p: Float) {
            progress = p
            page.translationX = PageMotion.incomingTranslation(p, width)
            scrim.alpha = PageMotion.scrimAlpha(p)
            page.invalidateOutline()
        }

        apply(0f)
        TransitionReadout.attach(activity, activity.javaClass.simpleName) { progress }
        val start = System.nanoTime()
        page.post(object : Runnable {
            override fun run() {
                val t = ((System.nanoTime() - start) / 1_000_000L).toFloat() / MS
                val eased = DecelerateInterpolator(1.6f).getInterpolation(t.coerceIn(0f, 1f))
                apply(eased)
                if (t < 1f) page.postOnAnimation(this) else {
                    page.clipToOutline = false
                    page.outlineProvider = null
                    scrim.alpha = 0f
                }
            }
        })
    }
}
