package com.fishbot.capture

import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager

/**
 * Every window this app puts over other apps is built here, so the rule that keeps his screen his
 * own lives in one file and can be checked without a phone:
 *
 *  - no window may cover the screen and take touches;
 *  - a window that covers the screen is always FLAG_NOT_TOUCHABLE and paints only;
 *  - a window that takes touches is sized to the small thing that owns them (the bubble, the panel).
 *
 * A full-screen touchable overlay is what made the phone feel dead: it swallowed every touch on the
 * device, and it came back on every restart because its open state was remembered.
 *
 * The type is not a detail. Android treats an accessibility overlay as trusted and an application
 * overlay as not, and while an untrusted overlay is up every touch the game receives carries
 * FLAG_WINDOW_IS_PARTIALLY_OBSCURED - and a touch inside its square carries FLAG_WINDOW_IS_OBSCURED.
 * Those bits are the standard "something is drawn over me" signal, and the bubble is up for the whole
 * of every run. The marker window was already built the trusted way, which is the proof that it works
 * on this phone; the visible windows are built the same way now, and nothing here is ever an
 * application overlay again.
 */
object OverlayWindows {

    fun bubble(size: Int, x: Int, y: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
        }

    /** The open panel: sized to itself, never to the screen, and only modal inside its own box. */
    /**
     * Real cross-window blur behind an overlay, on the versions that have it (Android 12 and up).
     * Below that there is no way to blur another app's pixels, so the panel falls back to its own
     * field and glows inside the glass. Wrapped, because a device that does not allow it simply
     * ignores the request instead of failing.
     */
    private fun WindowManager.LayoutParams.blurBehind(radiusDp: Int) {
        if (android.os.Build.VERSION.SDK_INT < 31) return
        runCatching {
            flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            blurBehindRadius = radiusDp
        }
    }

    fun panel(width: Int, height: Int, x: Int, y: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
            blurBehind(20)
        }

    /**
     * The dim behind the open panel. This is the only window that covers the screen and takes a
     * touch, and it takes exactly one: the tap that closes the panel. It is added when the panel
     * opens, removed the moment the panel closes, and it removes itself after twenty seconds even
     * if nothing is tapped. It is never restored from a saved state.
     */
    fun scrim(): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

    /** Recording markers: they paint dots and never take a touch. */
    fun marker(): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
}
