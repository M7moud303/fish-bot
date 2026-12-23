package com.fishbot.ui

import android.app.Activity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration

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

    /** The system's own slop, in pixels, not a fixed 8dp that ignores his touch scaling. */
    private val slopPx = ViewConfiguration.get(activity).scaledTouchSlop.toFloat()

    private val gesture = SwipeBack(
        widthPx = { page.width.toFloat() },
        slopPx = slopPx,
        density = density
    )

    private var running = false

    /**
     * True from the moment a gesture starts inside the page until it is released. A gesture that
     * started outside our region belongs to the page and to the system, and every move and up in it
     * is refused here so nothing is dragged by a finger that never began the drag.
     */
    var isTracking = false
        private set

    /** True when the event belonged to the back drag and must not reach the page. */
    fun onTouch(event: MotionEvent): Boolean {
        if (running) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // The outer 24dp belongs to the system's back gesture on 33+: starting there is the
                // system's drag, not ours, so its predictive-back contract stays honest.
                val edge = 24f * density
                val inside = event.rawX >= edge && event.rawX <= page.width - edge
                isTracking = inside
                if (!inside) return false
                gesture.onDown(event.rawX, event.rawY, event.eventTime)
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isTracking) return false
                if (gesture.onMove(event.rawX, event.rawY, event.eventTime)) {
                    // A real drag has begun: the page's own children get a cancel, or the one that
                    // took the down keeps waiting for a move that is never coming.
                    cancelChildren(event)
                    page.translationX = gesture.translation
                    return true
                }
                return false
            }
            MotionEvent.ACTION_UP -> {
                if (!isTracking) return false
                isTracking = false
                when (gesture.onUp(event.eventTime)) {
                    SwipeBack.Decision.COMPLETE -> {
                        NavTrace.markGesture(NavTrace.Source.BACK_GESTURE)
                        finishTravel()
                    }
                    SwipeBack.Decision.SETTLE -> settle()
                    SwipeBack.Decision.NONE -> Unit
                }
                return false
            }
            MotionEvent.ACTION_CANCEL -> {
                if (!isTracking) return false
                isTracking = false
                settle()
                return false
            }
        }
        return false
    }

    private fun cancelChildren(event: MotionEvent) {
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        (page as? android.view.ViewGroup)?.dispatchTouchEvent(cancel)
        cancel.recycle()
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
                // The page is told it is leaving before its translation is reset: resetting first
                // puts the page back on screen for a frame and then closes it, which reads as a
                // flash at the start of every close.
                onComplete(true)
                page.translationX = 0f
                running = false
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
