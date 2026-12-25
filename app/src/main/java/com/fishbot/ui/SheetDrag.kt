package com.fishbot.ui

import android.app.Activity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration

/**
 * A window is dismissed by pulling it down.
 *
 * He said «اقصد طريقه الويندوز»: a window is pulled down to close it, and it arrives the same way it
 * leaves. So the drag starts on the window's own chrome - the header and the strip above the
 * content - and never inside the scrolling content, which keeps the vertical axis for the list.
 * That is where the two used to fight, and the split is the answer: the chrome belongs to the
 * window, the list belongs to the page.
 *
 * The page follows the finger exactly, one translation, and the release either finishes the travel
 * from where the finger left it or springs back. There is no second animation layered on top: the
 * window has none of its own.
 */
class SheetDrag(
    private val activity: Activity,
    private val page: View,
    private val onDismiss: () -> Unit
) {
    private val density = activity.resources.displayMetrics.density

    /** The system's own slop, in pixels, not a fixed 8dp that ignores his touch scaling. */
    private val slopPx = ViewConfiguration.get(activity).scaledTouchSlop.toFloat()

    /** How far down the window's chrome reaches, measured from the top of the screen. */
    private val bandPx = 112f * density

    private var tracking = false
    private var dragging = false
    private var startY = 0f
    private var startX = 0f

    /** True when the event belonged to the pull and must not reach the page. */
    fun onTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tracking = page.translationY <= 0.5f && event.rawY <= bandPx
                dragging = false
                startY = event.rawY
                startX = event.rawX
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return false
                val dy = event.rawY - startY
                val dx = event.rawX - startX
                if (!dragging) {
                    // Down, and more down than sideways: a sideways finger is not a pull.
                    if (dy <= slopPx || dy <= kotlin.math.abs(dx)) return false
                    dragging = true
                }
                page.translationY = dy.coerceAtLeast(0f)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) {
                    tracking = false
                    return false
                }
                dragging = false
                tracking = false
                val height = page.height.toFloat()
                val travelled = page.translationY
                val far = height > 0f && travelled > height * 0.25f
                if (event.actionMasked == MotionEvent.ACTION_UP && far) {
                    // From where the finger left it, not from the top: the window keeps moving the
                    // way it was already going.
                    PageTransition.drop(activity) { onDismiss() }
                } else {
                    PageTransition.back(activity)
                }
                return true
            }
        }
        return false
    }
}
