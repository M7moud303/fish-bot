package com.fishbot.ui

import android.app.Activity
import android.view.MotionEvent
import android.view.View

/**
 * Back, driven by the finger, on a page inside the app's own window.
 *
 * A window animation cannot follow a finger - it plays after the gesture is over - so the drag has
 * to move the page itself. That is what this does: the page's translation is the drag distance, and
 * the release either finishes the travel from where the finger left it or puts the page back.
 *
 * The activity's window animation is switched off on the way out, because the page has already
 * travelled under his finger; letting the window animate as well would show the same move twice.
 */
class InteractiveBack(
    private val activity: Activity,
    private val page: View,
    private val onComplete: (Boolean) -> Unit
) {
    private val density = activity.resources.displayMetrics.density
    private val gesture = SwipeBack(
        widthPx = { page.width.toFloat() },
        slopPx = 8f * density,
        density = density
    )

    private var running = false

    /** True when the event belonged to the back drag and must not reach the page. */
    fun onTouch(event: MotionEvent): Boolean {
        if (running) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // The outer 24dp belongs to the system's back gesture on 33+: starting there is the
                // system's drag, not ours, so its predictive-back contract stays honest.
                val edge = 24f * density
                if (event.rawX < edge || event.rawX > page.width - edge) return false
                gesture.onDown(event.rawX, event.rawY, event.eventTime)
            }
            MotionEvent.ACTION_MOVE -> {
                if (gesture.onMove(event.rawX, event.rawY, event.eventTime)) {
                    page.translationX = gesture.translation
                    return true
                }
            }
            MotionEvent.ACTION_UP -> {
                when (gesture.onUp(event.eventTime)) {
                    SwipeBack.Decision.COMPLETE -> finishTravel()
                    SwipeBack.Decision.SETTLE -> settle()
                    SwipeBack.Decision.NONE -> Unit
                }
            }
            MotionEvent.ACTION_CANCEL -> settle()
        }
        return false
    }

    /** The rest of the travel, from wherever the finger left the page, then the page closes. */
    private fun finishTravel() {
        val width = page.width.toFloat()
        if (width <= 0f) {
            onComplete(true)
            return
        }
        running = true
        val remaining = (width - page.translationX).coerceAtLeast(0f)
        val ms = (180f * (remaining / width)).toLong().coerceAtLeast(60L)
        page.animate()
            .translationX(width)
            .setDuration(ms)
            .setInterpolator(android.view.animation.DecelerateInterpolator(1.1f))
            .withEndAction {
                page.translationX = 0f
                running = false
                onComplete(true)
            }
            .start()
    }

    private fun settle() {
        if (page.translationX == 0f) return
        running = true
        page.animate()
            .translationX(0f)
            .setDuration(180L)
            .setInterpolator(android.view.animation.DecelerateInterpolator(1.4f))
            .withEndAction { running = false }
            .start()
    }
}
