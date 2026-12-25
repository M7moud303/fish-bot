package com.fishbot.ui

import android.graphics.Bitmap
import android.os.SystemClock

/**
 * The newest frame the capture service produced, in memory, for the page's backdrop.
 *
 * The backdrop used to be fed by filesDir/last.jpg, and that file is written only while the settings
 * page is open: on a phone that had never opened settings there was no picture behind the page at
 * all, and after a visit there was a still from that visit, never the game being played now. The
 * capture service is producing frames the whole time a game runs, so it hands the newest one here
 * and the page draws that. Nothing is encoded and nothing is written to disk.
 *
 * The service publishes on its capture thread and the page reads on the main thread. The bitmap is
 * replaced rather than edited, the fields are volatile, and the previous frame is left to the
 * collector instead of being recycled - a reader may still be drawing it on the other thread.
 */
object LatestFrame {

    /** A sixth of the frame in each direction: at that size the stretch back is the blur itself. */
    private const val DIVISOR = 6

    /** At most one publish per this many milliseconds: a downscale per captured frame is not free. */
    private const val MIN_GAP_MS = 400L

    @Volatile
    var bitmap: Bitmap? = null
        private set

    /** Bumped on every publish, so a reader can tell a new frame from the one it already drew. */
    @Volatile
    var version: Long = 0L
        private set

    private var lastPublishAt = 0L

    /** Called from the capture thread with the frame it has just produced. */
    @JvmStatic
    fun publish(source: Bitmap) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastPublishAt < MIN_GAP_MS) return
        lastPublishAt = now
        val w = (source.width / DIVISOR).coerceAtLeast(1)
        val h = (source.height / DIVISOR).coerceAtLeast(1)
        if (source.width < DIVISOR || source.height < DIVISOR) return
        val small = runCatching { Bitmap.createScaledBitmap(source, w, h, true) }.getOrNull() ?: return
        bitmap = small
        version++
    }

    /** Drops the frame, for a capture that has stopped. */
    @JvmStatic
    fun clear() {
        bitmap = null
        version++
    }
}
