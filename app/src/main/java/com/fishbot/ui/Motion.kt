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
    fun settleIn(root: View, maxStaggered: Int = 12, delayMs: Long = 0L) {
        val cards = ArrayList<View>()
        collect(root, cards)
        val density = root.resources.displayMetrics.density
        cards.forEachIndexed { index, view ->
            val delay = delayMs + if (index < maxStaggered) index * STAGGER_MS else 0L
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

    /**
     * An accordion opens by growing: the view's height runs from zero to its measured height, and the
     * chevron beside it turns with it. Nothing else about the row changes, so the taught-row actions
     * are untouched.
     */
    fun expandHeight(view: View, durationMs: Long = 230L, delayMs: Long = 0L) {
        view.post {
            val target = view.measuredHeight
            if (target <= 0) return@post
            val params = view.layoutParams
            params.height = 0
            view.layoutParams = params
            val animator = android.animation.ValueAnimator.ofInt(0, target)
            animator.duration = durationMs
            animator.startDelay = delayMs
            animator.interpolator = DecelerateInterpolator(1.2f)
            animator.addUpdateListener { a ->
                val p = view.layoutParams
                p.height = a.animatedValue as Int
                view.layoutParams = p
            }
            animator.start()
        }
    }

    /** The chevron turns as the section opens, at the same speed. */
    fun turnChevron(chevron: View, open: Boolean, durationMs: Long = 220L) {
        chevron.animate()
            .rotation(if (open) 270f else 90f)
            .setDuration(durationMs)
            .setInterpolator(DecelerateInterpolator(1.2f))
            .start()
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
