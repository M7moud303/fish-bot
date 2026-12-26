package com.fishbot

import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import org.robolectric.shadows.ShadowLooper
import java.time.Duration

/**
 * Waits for the work a page hands to its own threads, without a fixed sleep.
 *
 * The render tests slept for 600ms and hoped: the covers decode on a worker inside HomeActivity and
 * the posts that place them come back on the looper, so what the frame contained depended on how
 * fast the machine was - the one thing a golden must not depend on. This drains the looper in small
 * steps and returns as soon as the page has stopped changing: the same number of pictures with a
 * drawable for two samples in a row. A page that never changes is finished in one step.
 *
 * It is still a wait, not a proof. What it removes is the guess at how long; what it cannot remove
 * is that HomeActivity's cover decode runs on threads it owns and offers nothing to join on. The
 * seam for that belongs in HomeActivity, which this track does not touch.
 */
object ShotWait {

    /** Drains until the picture stops arriving, then returns how many ImageViews carry one. */
    fun forCovers(root: View, quietMs: Long = 250, timeoutMs: Long = 5000): Int {
        val deadline = System.currentTimeMillis() + timeoutMs
        var last = -1
        var quiet = 0L
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.getShadowMainLooper().idleFor(Duration.ofMillis(50))
            val loaded = countLoaded(root)
            if (loaded == last) {
                quiet += 50
                if (quiet >= quietMs) return loaded
            } else {
                quiet = 0
                last = loaded
            }
        }
        return countLoaded(root)
    }

    /** Drains the looper for a fixed span, for a page whose work is all posts and no threads. */
    fun drain(ms: Long = 100) = ShadowLooper.getShadowMainLooper().idleFor(Duration.ofMillis(ms))

    private fun countLoaded(v: View): Int = when {
        v is ImageView -> if (v.drawable != null) 1 else 0
        v is ViewGroup -> (0 until v.childCount).sumOf { countLoaded(v.getChildAt(it)) }
        else -> 0
    }
}
