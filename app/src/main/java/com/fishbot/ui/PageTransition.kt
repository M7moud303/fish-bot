package com.fishbot.ui

import android.app.Activity
import android.view.Choreographer
import android.view.View

/**
 * The page move, drawn by the app itself.
 *
 * A page is a view over the field, so the app slides that view and nothing else: the field stays
 * still, the page travels in from the left on the way in and back out to the left on the way out,
 * and the platform's own window animation is switched off so the two never fight. That is why the
 * move is visible on a phone where the system window transition was being skipped.
 *
 * The frame clock is the display's own, driven here rather than through a system animator, so a
 * "no animation" system setting cannot turn the page move into a jump: the page always moves, over
 * a fixed 240ms in and 200ms out, and it is one translation on a view the GPU already has.
 */
object PageTransition {

    // Calm: one beat in and the same beat out, no overshoot, and the content settles just after the
    // page itself so the change reads as navigation rather than a redraw.
    /** The window's own enter time. The entry stagger waits for it so the two never overlap. */
    const val ENTER_MS: Long = 280L

    private const val IN_MS = 240f
    private const val OUT_MS = 240f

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
     * The page arrives: it starts one page-width to the left and comes to rest.
     *
     * The slide only. Alpha belongs to the window's own enter animation (nav_enter, a 160ms fade),
     * and this used to fight it: a ViewPropertyAnimator faded the page in while the frame loop wrote
     * alpha itself, so the two overwrote each other every frame and the fade jittered instead of
     * reading as one move. One owner per property - the window fades, this slides.
     */
    fun enter(activity: Activity, page: View) {
        PageTrace.add("enter ${activity.javaClass.simpleName}/${page.javaClass.simpleName}")
        if (!enabled || !slide) return
        val start = object : View.OnLayoutChangeListener {
            override fun onLayoutChange(
                v: View, left: Int, top: Int, right: Int, bottom: Int,
                oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int
            ) {
                val width = (right - left).toFloat()
                if (width <= 0f) return
                v.removeOnLayoutChangeListener(this)
                v.translationX = -width
                v.scaleX = 0.985f
                v.scaleY = 0.985f
                drive(v, -width, 0f, IN_MS, accelerate = false, fade = false, end = null)
            }
        }
        page.addOnLayoutChangeListener(start)
        // A page that is already laid out (a rebuild, a return) starts moving now.
        if (page.width > 0) {
            page.removeOnLayoutChangeListener(start)
            page.translationX = -page.width.toFloat()
            page.scaleX = 0.985f
            page.scaleY = 0.985f
            drive(page, -page.width.toFloat(), 0f, IN_MS, accelerate = false, fade = false, end = null)
        }
    }

    /**
     * The page leaves to the right, back the way it came in, and only then is the activity
     * finished. Entry from the left, exit to the right: the move mirrors itself, so a page always
     * appears to come from the same side it returns to.
     */
    fun leave(activity: Activity, page: View, then: () -> Unit) {
        if (!enabled || !slide) {
            then()
            return
        }
        val width = page.width.toFloat().takeIf { it > 0f }
            ?: activity.window?.decorView?.width?.toFloat()?.takeIf { it > 0f }
            ?: 0f
        if (width <= 0f) {
            then()
            return
        }
        PageTrace.add("leave tx=${page.translationX.toInt()} rot=${page.rotation} sx=${page.scaleX} sy=${page.scaleY}")
        // Leaving is the one move with no window animation under it, so here the fade is this
        // loop's own: the page goes out the way it came in.
        drive(page, page.translationX, width, OUT_MS, accelerate = true, fade = true, end = then)
    }

    /** Stops a running move and puts the page where it belongs. Used by the render harness. */
    fun settle(page: View) {
        page.translationX = 0f
    }

    private fun drive(
        view: View,
        from: Float,
        to: Float,
        durationMs: Float,
        accelerate: Boolean,
        fade: Boolean,
        end: (() -> Unit)?
    ) {
        // The move's zero is the first frame the Choreographer hands us, not a clock read taken
        // before it: the two can be on different bases, and a mismatch made the page jump straight
        // to its end position instead of travelling there.
        var begin = -1L
        val choreographer = Choreographer.getInstance()
        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (begin < 0L) begin = frameTimeNanos
                val elapsed = (frameTimeNanos - begin) / 1_000_000f
                val t = (elapsed / durationMs).coerceIn(0f, 1f)
                // In: fast away, settling at rest. Out: starting at rest, gathering as it leaves.
                val eased = if (accelerate) t * t else 1f - (1f - t) * (1f - t) * (1f - t)
                view.translationX = from + (to - from) * eased
                // The same move, on the other channel: a window settling, not a card sliding.
                // Alpha is written here only when this loop owns it (see enter).
                if (accelerate) {
                    if (fade) view.alpha = 1f - eased
                    view.scaleX = 1f - 0.04f * eased
                    view.scaleY = 1f - 0.04f * eased
                } else {
                    view.scaleX = 0.985f + 0.015f * eased
                    view.scaleY = 0.985f + 0.015f * eased
                }
                if (t < 1f) {
                    choreographer.postFrameCallback(this)
                } else {
                    view.translationX = to
                    if (fade) view.alpha = if (accelerate) 0f else 1f
                    view.scaleX = 1f
                    view.scaleY = 1f
                    PageTrace.add(
                        "end tx=${view.translationX.toInt()} rot=${view.rotation} " +
                            "sx=${view.scaleX} sy=${view.scaleY} a=${view.alpha}"
                    )
                    end?.invoke()
                }
            }
        }
        choreographer.postFrameCallback(callback)
    }
}
