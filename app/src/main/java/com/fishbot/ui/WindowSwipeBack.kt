package com.fishbot.ui

import android.app.Activity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs

/**
 * The sideways drag that takes a page away, for a page that is its own Activity.
 *
 * His rule is «السحب شغال ف كله»: swipe back from anywhere on the page, both edges, and never only
 * from the edge of the screen. [DoorFrame] already does that for the pages opened from home; a page
 * that is a window of its own had only [SheetDrag], which is a pull DOWN from the top strip and
 * deliberately never starts inside the list. So a horizontal swipe on the merged bot page did
 * nothing at all.
 *
 * This is DoorFrame's rule, unchanged and deliberately duplicated rather than moved, because the door
 * is the gesture he has already signed off and it is not being rewritten in the same change:
 *
 *  - The gesture is decided once, from the dominant axis of the first movement. A vertical drag
 *    belongs to the list and is never taken; a horizontal one is the way back.
 *  - It is decided from the Activity's dispatch, so a list that calls
 *    requestDisallowInterceptTouchEvent the moment it starts scrolling cannot take the gesture away
 *    from the page - which is exactly why the swipe never worked from inside a list before.
 */
class WindowSwipeBack(
    private val activity: Activity,
    private val page: View,
    private val onBack: () -> Unit
) {
    private val slop = ViewConfiguration.get(activity).scaledTouchSlop
    private val minFling = ViewConfiguration.get(activity).scaledMinimumFlingVelocity.toFloat()

    private var downRawX = 0f
    private var downRawY = 0f
    private var downAt = 0L
    private var decided = false
    private var dragging = false
    private var closing = false

    private companion object {
        /** How far a slow drag has to travel before it counts as going back. */
        const val CLOSE_FRACTION = 0.35f
        const val SLIDE_MS = 140L
    }

    /** True when the event belongs to the swipe and must not reach the page. */
    fun onTouch(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (closing) return true
                downRawX = ev.rawX
                downRawY = ev.rawY
                downAt = System.currentTimeMillis()
                decided = false
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (closing) return true
                if (!decided) {
                    val dx = ev.rawX - downRawX
                    val dy = ev.rawY - downRawY
                    if (abs(dx) < slop && abs(dy) < slop) return false
                    decided = true
                    dragging = abs(dx) > abs(dy) * 1.2f
                    if (!dragging) return false
                }
                if (!dragging) return false
                // Only in the closing direction: pulling the other way would open a gap on the
                // wrong edge.
                page.translationX = (closeDirection() * (ev.rawX - downRawX)).coerceAtLeast(0f)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) {
                    decided = false
                    return false
                }
                dragging = false
                decided = false
                val travel = closeDirection() * page.translationX
                val elapsed = (System.currentTimeMillis() - downAt).coerceAtLeast(1)
                val speed = travel / elapsed * 1000f
                if (ev.actionMasked == MotionEvent.ACTION_UP &&
                    (travel > page.width * CLOSE_FRACTION || speed > minFling)
                ) {
                    slideOut()
                } else {
                    settleBack()
                }
                return true
            }
        }
        return false
    }

    /** Which way is away: the layout's own direction, because the phone is Arabic. */
    private fun closeDirection(): Float =
        if (page.layoutDirection == View.LAYOUT_DIRECTION_RTL) 1f else -1f

    private fun slideOut() {
        if (closing) return
        closing = true
        val target = closeDirection() * page.width.toFloat()
        page.animate().translationX(target).setDuration(SLIDE_MS).withEndAction { onBack() }.start()
    }

    private fun settleBack() {
        page.animate().translationX(0f).setDuration(SLIDE_MS).start()
    }
}
