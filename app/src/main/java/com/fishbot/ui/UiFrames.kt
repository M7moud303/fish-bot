package com.fishbot.ui

import android.view.Choreographer

/**
 * What the page actually costs on the phone: the gap between one drawn frame and the next.
 *
 * Nothing is allocated per frame - the samples land in a fixed ring - and nothing runs unless a
 * page attaches it. It is read on the tree page, so the numbers come from the device he holds
 * rather than from a bench on a build machine.
 */
object UiFrames {

    private const val CAPACITY = 300
    private val samples = LongArray(CAPACITY)
    private var count = 0
    private var cursor = 0
    private var lastFrame = 0L
    private var running = false

    /**
     * The worst frame and the count of bad ones since this page came up.
     *
     * The ring only holds the last five seconds, which is not long enough for the thing that
     * matters: he scrolls home, then walks to the page that shows the numbers, and by the time he
     * gets there the scroll has rolled out of the ring. These two survive the page change, so the
     * question "what did that scroll cost" still has an answer when he arrives.
     */
    private var worstSinceReset = 0L
    private var overSinceReset = 0

    private val callback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            if (lastFrame != 0L) {
                val ms = (frameTimeNanos - lastFrame) / 1_000_000L
                // A long gap IS the lag he feels: a 300ms freeze while a page is built is exactly
                // the frame that must not be thrown away. Only a gap past 5s is the app being away.
                if (ms in 0..5000) {
                    samples[cursor] = ms
                    cursor = (cursor + 1) % CAPACITY
                    if (count < CAPACITY) count++
                    if (ms > worstSinceReset) worstSinceReset = ms
                    if (ms > 32) overSinceReset++
                }
            }
            lastFrame = frameTimeNanos
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    /** Called by a page once it is up. Safe to call twice. */
    fun attach() {
        // The harness has no frame clock: a callback that re-posts itself every frame would spin
        // there forever, which is exactly what it was doing.
        if (!PageTransition.enabled) return
        if (running) return
        running = true
        lastFrame = 0L
        // A fresh look starts here, so a scroll he does now is not hidden by one from an hour ago.
        worstSinceReset = 0L
        overSinceReset = 0
        Choreographer.getInstance().postFrameCallback(callback)
    }

    fun detach() {
        running = false
        lastFrame = 0L
        Choreographer.getInstance().removeFrameCallback(callback)
    }

    fun reset() {
        count = 0
        cursor = 0
        worstSinceReset = 0L
        overSinceReset = 0
    }

    /**
     * The worst frame and how many went over 32ms since this page came up.
     *
     * Plain ASCII on purpose: it is a diagnostic line, and a diagnostic line that arrives as
     * question marks through a patch is worse than no line at all.
     */
    fun sinceReset(): String =
        if (worstSinceReset <= 0L) ""
        else "since reset: worst " + worstSinceReset + "ms, " + overSinceReset + " frames over 32ms"


    /** p50 / p95 / worst of the last frames, in milliseconds. Empty until a few frames are in. */
    fun summary(): String {
        if (count < 10) return ""
        val copy = LongArray(count)
        for (i in 0 until count) copy[i] = samples[i]
        copy.sort()
        val p50 = copy[(count * 0.50).toInt().coerceAtMost(count - 1)]
        val p95 = copy[(count * 0.95).toInt().coerceAtMost(count - 1)]
        val worst = copy[count - 1]
        val over = copy.count { it > 32 }
        return "الإطار: وسط $p50 • 95% $p95 • أسوأ $worst مللي • $over فريم فوق 32"
    }
}
