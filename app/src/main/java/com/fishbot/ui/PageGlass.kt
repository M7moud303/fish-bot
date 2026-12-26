package com.fishbot.ui

import android.graphics.Bitmap
import android.view.View
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * One blurred capture per page, shared by every surface on it.
 *
 * A surface cannot photograph the page by itself: a page of twenty rows would be twenty captures,
 * and one capture is a whole page drawn small plus a blur, which is the most expensive thing on the
 * screen. So the page is photographed once, when it settles, and every surface draws its own
 * rectangle of that one bitmap. [EdgeFogView] already does exactly this for its two bands; this is
 * the same idea with more than one subscriber.
 *
 * The capture runs with [capturing] set, and every surface skips its own drawing while it is set.
 * Without that a surface photographs itself, and the glass shows a picture of itself instead of what
 * is behind it.
 */
object PageGlass {

    /**
     * Half scale, not a quarter: «البلور في التطبيق مش أحسن حاجه». A quarter-scale capture throws
     * away three quarters of the page before the blur ever runs, so no radius can put the detail
     * back - it reads as a smear. Half scale is four times the pixels and keeps enough of the page
     * for the blur to read as glass. It is paid once per capture, not per frame.
     */
    const val SCALE = 0.5f

    /**
     * The radius every surface on the page is blurred at, in the capture's own pixels: 6 at quarter
     * scale is about 48 real pixels of fall-off at 3x, which is what makes a row's letters a smudge
     * rather than a word. 4 is the next step down (about 32 real pixels) if he wants it lighter.
     * A field rather than a constant so the harness can render a step without a rebuild.
     */
    @JvmField
    var BLUR: Int = 8

    /** How long a capture stays good. The bands use the same number. */
    private const val MIN_GAP_MS = 250L

    /** How long after the last scroll the page counts as still. */
    private const val SETTLE_MS = 120L

    /**
     * True while the page is being drawn into a capture. Every surface must skip its own glass: a
     * surface that draws while the page is being photographed photographs itself.
     */
    @JvmField
    var capturing: Boolean = false

    /** Off, nothing captures and every surface draws its plain material. */
    @JvmField
    var enabled: Boolean = true

    /** How many captures have been taken, for the cost harness. */
    @JvmField
    var captures: Int = 0

    class Glass(host: View) {
        private val ref = WeakReference(host)
        val host: View? get() = ref.get()

        var bitmap: Bitmap? = null
            private set
        var takenAt: Long = 0L
            private set

        private val settle = Runnable { captureNow() }

        /** Takes a capture now, unless the one on hand is still fresh. [force] ignores the throttle. */
        fun captureNow(force: Boolean = false) {
            if (!enabled) return
            val view = ref.get() ?: return
            if (view.width <= 0 || view.height <= 0) return
            val now = System.currentTimeMillis()
            if (!force && bitmap != null && now - takenAt < MIN_GAP_MS) return
            capturing = true
            // The capture and the publish happen under the same lock the recycles take, so a bitmap
            // cannot be freed between being filled and being handed to the views that draw it.
            val fresh = try {
                synchronized(CardBlur.captureLock) {
                    CardBlur.captureSource(view, BLUR)
                }
            } finally {
                capturing = false
            }
            if (fresh != null) {
                captures++
                // The old bitmap is not recycled: every surface holds it through a shader or an
                // ImageView until it redraws, and recycling it under them is a crash, not a saving.
                bitmap = fresh
                takenAt = now
                view.invalidate()
            }
        }

        /** One capture, after the page stops moving - never one per surface. */
        fun schedule() {
            val view = ref.get() ?: return
            view.removeCallbacks(settle)
            view.postDelayed(settle, SETTLE_MS)
        }
    }

    private val hosts = WeakHashMap<View, Glass>()

    /**
     * Makes [host] the page that the surfaces inside it sample. One call per page, and the switch
     * that decides whether a page has glass at all: a page that never calls this keeps its plain
     * material, which is how the change is staged page by page.
     */
    fun install(host: View): Glass {
        hosts[host]?.let { return it }
        val glass = Glass(host)
        hosts[host] = glass
        host.viewTreeObserver.addOnScrollChangedListener { glass.schedule() }
        host.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> glass.schedule() }
        host.post { glass.captureNow() }
        return glass
    }

    /**
     * The glass on [host], if that page has one. A lookup, never an install: a page that did not ask
     * for glass must not get one because something looked at it.
     */
    fun of(host: View): Glass? = hosts[host]

    /** The page this view sits in, resolved by walking up to a registered host. */
    fun hostFor(v: View): Glass? {
        if (!enabled || capturing) return null
        if (hosts.isEmpty()) return null
        var p: View? = v
        var guard = 0
        while (p != null && guard++ < 40) {
            hosts[p]?.let { return it }
            p = p.parent as? View
        }
        return null
    }
}
