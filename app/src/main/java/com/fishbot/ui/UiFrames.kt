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
    }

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
