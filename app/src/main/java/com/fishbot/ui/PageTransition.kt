package com.fishbot.ui

import android.app.Activity
import android.view.Choreographer
import android.view.View

/**
 * The page move, drawn by the app itself.
 *
 * A page is a view over the field, so the app slides that view and nothing else: the field stays
 * still, the page travels in from the left and comes to rest, and the platform's own window
 * animation is switched off so the two never fight. That is why the move is visible on a phone
 * where the system window transition was being skipped.
 *
 * This file is the move in. There is no move out here: a page that leaves is a page of the deck, and
 * the deck slides it, so an exit animation underneath it was the same page going out twice. The
 * leave() that did that had no callers and is gone; so did its OUT_MS, which the header claimed was
 * 200ms and was 240.
 *
 * The frame clock is the display's own, driven here rather than through a system animator, so a
 * "no animation" system setting cannot turn the page move into a jump: the page always moves, over
 * a fixed 240ms, and it is one translation on a view the GPU already has.
 */
object PageTransition {

    // Calm: one beat in, no overshoot, and the content settles just after the page itself so the
    // change reads as navigation rather than a redraw.
    /** The window's own enter time. The entry stagger waits for it so the two never overlap. */
    const val ENTER_MS: Long = 280L

    /** The window's own move in: it rises from the bottom edge. */
    const val RISE_MS: Long = 280L

    /** The window's own move out: it goes back down the way it came. */
    const val DROP_MS: Long = 200L

    /** Off in the render harness, where a page is drawn the moment it is built. */
    @JvmField
    var enabled: Boolean = true

    /**
     * The page slide inside the window. Off: the move is the window's own animation now (220ms in,
     * 180ms back), and two moves at once would read as one slow, doubled one.
     */
    @JvmField
    var slide: Boolean = true

    /**
     * The clock the move runs on. On a phone this is the frame clock the Choreographer hands back,
     * which is the same nanoTime base; the render harness swaps in the scheduler's clock so it can
     * step through the move and photograph it.
     */
    @JvmField
    var clock: () -> Long = { System.nanoTime() }

    /**
     * The page slides in inside its own window, after its content has been built.
     *
     * The window itself only fades now: an empty window sliding in is the grey panel with no content
     * in it that he filmed, because the window's animation starts before the page has drawn a single
     * frame. The motion moved inside, where the content is already there to carry it.
     */
    fun enterPage(activity: Activity) {
        if (!enabled || !slide) return
        val content = activity.findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        val page = if (content.childCount > 0) content.getChildAt(0) else return
        enter(activity, page)
    }

    /**
     * The page arrives the way a window does: it rises from the bottom edge and comes to rest.
     *
     * This was a slide in from the left, and the window it lives in used to slide too. He settled on
     * a window - «اقصد طريقه الويندوز» - and a window arrives the way it leaves: from below. One
     * motion in the app, for home and for every sub-page, so there is nothing to read as two.
     */
    fun enter(activity: Activity, page: View) {
        PageTrace.add("enter ${activity.javaClass.simpleName}/${page.javaClass.simpleName}")
        if (!enabled || !slide) return
        val start = object : View.OnLayoutChangeListener {
            override fun onLayoutChange(
                v: View, left: Int, top: Int, right: Int, bottom: Int,
                oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int
            ) {
                val height = (bottom - top).toFloat()
                if (height <= 0f) return
                v.removeOnLayoutChangeListener(this)
                v.translationY = height
                // The move says when it landed: the trace closes the record there, not at its own
                // deadline.
                driveY(v, height, 0f, RISE_MS.toFloat()) { NavTrace.moved() }
            }
        }
        page.addOnLayoutChangeListener(start)
        // A page that is already laid out (a rebuild, a return) starts moving now.
        if (page.height > 0) {
            page.removeOnLayoutChangeListener(start)
            page.translationY = page.height.toFloat()
            driveY(page, page.height.toFloat(), 0f, RISE_MS.toFloat()) { NavTrace.moved() }
        }
    }

    /**
     * A sub-page's window rises from the bottom edge and comes to rest.
     *
     * The window has no animation of its own any more (Theme.FishBot.Pushed, windowAnimationStyle
     * @null), which is what removed the black wipe: the system was fading the new window in from
     * nothing over a dark background. The move has to be the page's, then, and this is it - one
     * translation on the root view, ease-out, on the frame clock.
     */
    fun rise(activity: Activity) {
        if (!enabled) return
        val content = activity.findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        val page = if (content.childCount > 0) content.getChildAt(0) else return
        val start = object : View.OnLayoutChangeListener {
            override fun onLayoutChange(
                v: View, left: Int, top: Int, right: Int, bottom: Int,
                oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int
            ) {
                val height = (bottom - top).toFloat()
                if (height <= 0f) return
                v.removeOnLayoutChangeListener(this)
                v.translationY = height
                // The move says when it landed: the trace closes the record there, not at its own
                // deadline.
                driveY(v, height, 0f, RISE_MS.toFloat()) { NavTrace.moved() }
            }
        }
        page.addOnLayoutChangeListener(start)
        if (page.height > 0) {
            page.removeOnLayoutChangeListener(start)
            page.translationY = page.height.toFloat()
            driveY(page, page.height.toFloat(), 0f, RISE_MS.toFloat()) { NavTrace.moved() }
        }
    }

    /**
     * The window goes back down, and [onDone] runs when it has landed.
     *
     * A page that already moved under his finger - the back drag - finishes now instead: dropping it
     * as well would be the same page leaving twice, once sideways and once down.
     */
    fun drop(activity: Activity, onDone: () -> Unit) {
        val content = activity.findViewById<android.view.ViewGroup>(android.R.id.content)
        val page = if (content != null && content.childCount > 0) content.getChildAt(0) else null
        if (!enabled || page == null || page.height <= 0 || page.translationX != 0f) {
            onDone()
            return
        }
        driveY(page, page.translationY, page.height.toFloat(), DROP_MS.toFloat()) {
            NavTrace.moved()
            onDone()
        }
    }

    /** A pull that was not far enough: the window springs back to its rest, the way it came. */
    fun back(activity: Activity) {
        val content = activity.findViewById<android.view.ViewGroup>(android.R.id.content)
        val page = if (content != null && content.childCount > 0) content.getChildAt(0) else null
        if (page == null || page.translationY <= 0f) return
        driveY(page, page.translationY, 0f, DROP_MS.toFloat()) {}
    }

    /**
     * One translation on the Y channel, from [from] to [to], on the display's frame clock.
     *
     * [onDone] runs once the move has landed, or at once when there is nothing to move.
     */
    private fun driveY(view: View, from: Float, to: Float, durationMs: Float, onDone: () -> Unit) {
        if (from == to) {
            view.translationY = to
            onDone()
            return
        }
        var begin = -1L
        val choreographer = Choreographer.getInstance()
        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (begin < 0L) begin = frameTimeNanos
                val elapsed = (frameTimeNanos - begin) / 1_000_000f
                val t = (elapsed / durationMs).coerceIn(0f, 1f)
                // In: fast away from the edge, settling at rest. Out: the same curve, read the other
                // way, so the window leaves the way it arrived instead of snapping off.
                val eased = if (to == 0f) 1f - (1f - t) * (1f - t) * (1f - t)
                else t * t * t
                view.translationY = from + (to - from) * eased
                if (t < 1f) {
                    choreographer.postFrameCallback(this)
                } else {
                    view.translationY = to
                    onDone()
                }
            }
        }
        choreographer.postFrameCallback(callback)
    }

}
