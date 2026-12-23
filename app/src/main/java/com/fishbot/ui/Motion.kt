package com.fishbot.ui

import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * The spec's motion, section 6, in one place.
 *
 * Press and release live in `IosMotion` (0.97 / 0.90 over 90ms, back over 230ms at
 * Overshoot(1.25)); these are the two entries the pages and dialogs need. Both are short, both use
 * the same easing family, and both end on the view's resting state, so a still frame of a settled
 * screen is identical to the frame before the animation started.
 */
object Motion {

    private const val ENTER_MS = 200L
    private const val STAGGER_MS = 24L
    private const val RISE_DP = 8f

    /** Cards settle in, one just after the other, instead of appearing all at once. */
    fun settleIn(root: View, maxStaggered: Int = 12) {
        val cards = ArrayList<View>()
        collect(root, cards)
        val density = root.resources.displayMetrics.density
        cards.forEachIndexed { index, view ->
            val delay = if (index < maxStaggered) index * STAGGER_MS else 0L
            view.alpha = 0f
            view.translationY = RISE_DP * density
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delay)
                .setDuration(ENTER_MS)
                .setInterpolator(DecelerateInterpolator(1.4f))
                .start()
        }
    }

    /** A dialog arrives from 0.96 rather than popping. */
    fun scaleIn(view: View) {
        view.alpha = 0f
        view.scaleX = 0.96f
        view.scaleY = 0.96f
        view.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(ENTER_MS)
            .setInterpolator(DecelerateInterpolator(1.4f))
            .start()
    }

    private fun collect(view: View, out: MutableList<View>) {
        val bg = view.background
        if (bg is RowDrawable || bg is GlassCardDrawable) out.add(view)
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) collect(view.getChildAt(i), out)
        }
    }
}
