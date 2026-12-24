package com.fishbot.ui

import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent
import kotlin.math.abs

/**
 * Moving between pages with a swipe, since the back control is gone. One rule set on every page,
 * so the gesture behaves the same wherever he lands.
 *
 * The old rule asked for a 96dp throw that also had to be fast enough to count as a fling, which is
 * why it felt fussy. This one is distance, not speed: a horizontal drag of 48dp with the sideways
 * travel at least 1.4x the vertical is enough, and it lands the moment the finger crosses that
 * distance instead of waiting for it to lift. A quick flick still works, at a shorter distance, so
 * a short fast throw is not ignored either.
 *
 * It is watched at the activity, before its children see the event, so a swipe still works over a
 * card, a grid, a row or a button. A page only refuses through [canGo] when it is genuinely busy;
 * an open panel is not busy, and neither is a running capture - the page it is on stays usable.
 */
object SwipeBetween {

    /** A drag this far sideways is a page move. 48dp is about a thumb's width of travel. */
    private const val COMMIT_DP = 48f

    /** A quick throw only needs to cover this much ground. */
    private const val FLICK_DP = 26f

    /**
     * Sideways has to beat vertical by this much, so a scroll or a diagonal is never a page move.
     * The deck reads the same number when it decides whether a finger belongs to it: one rule for
     * the sideways gesture, wherever it is being watched.
     */
    const val RATIO = 1.4f

    /** Fast enough to count as a throw rather than a drag, in dp per second. */
    private const val FLICK_VELOCITY_DP = 320f

    /**
     * The first 24dp of either edge belongs to Android's back gesture. A drag that starts there is
     * never ours, so the two systems cannot fight over the same strip of screen.
     */
    private const val EDGE_DP = 24f

    /**
     * Which way a horizontal drag means. One mapping, on every page.
     *
     * It follows the deck: home sits to the right of settings, so a rightward drag is the way
     * deeper into the app and a leftward drag is the way back. The deck moves 1:1 with the finger
     * in that direction, and every other page has to mean the same thing by the same motion, or the
     * same swipe does two different things depending on where he is.
     */
    enum class Direction { DEEPER, BACK }

    /**
     * The mapping itself lives in [NavDirection], so the drag and the detector cannot come to mean
     * different things by the same swipe. A rightward drag is the way deeper because that is the
     * side the deeper page comes from.
     */
    fun direction(dx: Float): Direction =
        if ((dx > 0f) == NavDirection.DEEPER_FROM_RIGHT) Direction.DEEPER else Direction.BACK

    fun detector(
        context: Context,
        canGo: () -> Boolean = { true },
        onForward: () -> Unit = {},
        onBack: () -> Unit = {}
    ): GestureDetector {
        val density = context.resources.displayMetrics.density
        val commit = COMMIT_DP * density
        val flick = FLICK_DP * density
        val flickVelocity = FLICK_VELOCITY_DP * density
        val edge = EDGE_DP * density
        val screenWidth = context.resources.displayMetrics.widthPixels.toFloat()

        var downX = 0f
        var downY = 0f
        var fired = false

        fun land(dx: Float) {
            if (fired || !canGo()) return
            fired = true
            PageTrace.add("swipe dx=${dx.toInt()} dir=" + (if (dx < 0) "fwd" else "back"))
            // The move is decided here, before the finger lifts: the trace measures from now.
            NavTrace.markGesture(NavTrace.Source.SWIPE)
            // Right to left goes deeper; left to right is the way back. One place decides it.
            when (direction(dx)) {
                Direction.DEEPER -> onForward()
                Direction.BACK -> onBack()
            }
        }

        return GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {

            override fun onDown(e: MotionEvent): Boolean {
                downX = e.x
                downY = e.y
                // A finger that lands in the system's own back strip is not a page swipe.
                fired = e.x < edge || e.x > screenWidth - edge
                return true
            }

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                if (e1 == null) return false
                val totalX = e2.x - downX
                val totalY = e2.y - downY
                if (fired) return false
                if (abs(totalX) < abs(totalY) * RATIO) return false
                if (abs(totalX) >= commit) land(totalX)
                return false
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null || fired) return false
                val totalX = e2.x - downX
                val totalY = e2.y - downY
                if (abs(totalX) < flick) return false
                if (abs(totalX) < abs(totalY) * RATIO) return false
                if (abs(velocityX) < flickVelocity) return false
                if (abs(velocityX) < abs(velocityY)) return false
                land(totalX)
                return false
            }
        })
    }
}
