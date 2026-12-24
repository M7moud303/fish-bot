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

    /**
     * Cards settle in, one just after the other, instead of appearing all at once.
     *
     * Past [maxStaggered] the delay stops growing instead of falling back to zero: a list with more
     * than twelve cards used to have every card after the twelfth land on the first frame, so the
     * tail of a long page appeared before its own beginning.
     */
    fun settleIn(root: View, maxStaggered: Int = 12, delayMs: Long = 0L) {
        val cards = ArrayList<View>()
        collect(root, cards)
        val density = root.resources.displayMetrics.density
        cards.forEachIndexed { index, view ->
            val step = if (index < maxStaggered) index else maxStaggered
            val delay = delayMs + step * STAGGER_MS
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
    /**
     * One grower per view. A second tap while the first grow was running used to start a second
     * animator that took the height back to zero and grew it again, so the section collapsed and
     * re-opened under the finger. The running one is cancelled here and the new one continues from
     * the height the view has right now, towards the height it was always going to.
     */
    private val growers = java.util.WeakHashMap<View, android.animation.ValueAnimator>()
    private val growTargets = java.util.WeakHashMap<View, Int>()

    fun expandHeight(view: View, durationMs: Long = 230L, delayMs: Long = 0L) {
        growers.remove(view)?.cancel()
        view.post {
            val target = growTargets[view] ?: view.measuredHeight
            if (target <= 0) return@post
            growTargets[view] = target
            val params = view.layoutParams
            val from = params.height.coerceIn(0, target)
            val animator = android.animation.ValueAnimator.ofInt(from, target)
            animator.duration = durationMs
            animator.startDelay = delayMs
            animator.interpolator = DecelerateInterpolator(1.2f)
            animator.addUpdateListener { a ->
                val p = view.layoutParams
                p.height = a.animatedValue as Int
                view.layoutParams = p
            }
            animator.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (growers[view] === animation) {
                        growers.remove(view)
                        growTargets.remove(view)
                    }
                }
            })
            growers[view] = animator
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
