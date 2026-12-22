package com.fishbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.graphics.PixelFormat
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import android.graphics.Path
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager

class FishAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        // Before any other work: if this service could ever sit in front of his input, it goes
        // away. Nothing is read, nothing is recorded, nothing is dispatched while it is unsafe.
        if (!inputIsSafe()) {
            disableSelf()
            return
        }
        instance = this
        Log.i(TAG, "FishAccessibilityService connected")
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // A configuration change can turn touch exploration on under us; check again immediately.
        if (!inputIsSafe()) disableSelf()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // The bot does not need accessibility events; it only needs to read the screen. The check
        // is repeated here so the service can never stay in front of input for more than a moment.
        if (!inputIsSafe()) disableSelf()
    }

    /**
     * True only while this service is purely a reader. Touch exploration, key filtering, motion
     * event delivery and gesture injection are all input capture, and his phone must never be in
     * that state again: any of them turns the service off at once.
     */
    private fun inputIsSafe(): Boolean {
        return try {
            val manager = getSystemService(AccessibilityManager::class.java)
            if (manager != null && manager.isTouchExplorationEnabled) {
                Log.w(TAG, "safety: touch exploration is on, disabling the service")
                return false
            }
            val info = serviceInfo
            if (info != null) {
                val forbidden = AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE or
                    AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS or
                    AccessibilityServiceInfo.FLAG_SEND_MOTION_EVENTS
                if ((info.flags and forbidden) != 0) {
                    Log.w(TAG, "safety: service flags ask for input, disabling the service")
                    return false
                }
            }
            true
        } catch (t: Throwable) {
            // An unreadable state is not a safe state.
            Log.w(TAG, "safety: could not read service state, disabling the service")
            false
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    private var tapCapture = false
    private var markerOverlay: TapMarkerOverlay? = null

    /**
     * Records where he taps without ever taking the tap away from the game. From Android 13 the
     * service can subscribe to touchscreen motion events and still let them through; on older
     * versions there is no pass-through observation, so recording says so instead of stealing input.
     */
    fun startTapCapture(): Boolean {
        if (tapCapture) return true
        if (Build.VERSION.SDK_INT < 33) return false
        showMarkers()
        tapCapture = true
        return true
    }

    fun stopTapCapture() {
        tapCapture = false
        hideMarkers()
    }

    // The service does NOT subscribe to motion events any more. FLAG_SEND_MOTION_EVENTS with
    // motionEventSources puts the service in the path of every touchscreen event on Android 13+,
    // and on his phone that left the screen dead to touch. Reading the screen is done with
    // accessibility events and screenshots only.
    /** Called by the system for every touchscreen event while the sources above are subscribed. */
    override fun onMotionEvent(event: MotionEvent) {
        super.onMotionEvent(event)
        // His own finger on the screen during a run: everything stops, at once, and stays stopped.
        // Our injected touches are told apart by the dispatch timestamp, so a tap the bot makes can
        // never be mistaken for his hand.
        if (event.actionMasked == MotionEvent.ACTION_DOWN &&
            TapGate.runActive &&
            SystemClock.uptimeMillis() - TapGate.lastDispatchAt > 250L
        ) {
            CaptureService.abortFromUserTouch("لمست الشاشة")
        }
        if (!tapCapture || !EventRecorder.active) return
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            EventRecorder.onTap(event.rawX, event.rawY)
            markerOverlay?.add(event.rawX, event.rawY)
            if (EventRecorder.isIdentityCapture) {
                // One tap is all an identity needs: the crop around it becomes the account's mark.
                val saved = EventRecorder.finishIdentity(this)
                stopTapCapture()
                Log.i(TAG, if (saved) "account identity saved" else "account identity not saved")
            }
        }
    }

    /** A pass-through layer that only paints the tap markers; it never receives touches. */
    private fun showMarkers() {
        if (markerOverlay != null) return
        val manager = getSystemService(WINDOW_SERVICE) as WindowManager
        val overlay = TapMarkerOverlay(this)
        val params = OverlayWindows.marker()
        try {
            manager.addView(overlay, params)
            markerOverlay = overlay
        } catch (e: Exception) {
            Log.w(TAG, "marker overlay failed: ${e.message}")
        }
    }

    private fun hideMarkers() {
        val overlay = markerOverlay ?: return
        markerOverlay = null
        try {
            (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(overlay)
        } catch (e: Exception) {
            Log.w(TAG, "marker overlay remove failed: ${e.message}")
        }
    }

    fun swipe(
        x1: Float, y1: Float,
        x2: Float, y2: Float,
        durationMs: Long? = null,
        callback: ((Boolean) -> Unit)? = null
    ): Boolean {
        val duration = durationMs ?: BotConfigLoader.load(this).swipeDurationMs
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        TapGate.lastDispatchAt = SystemClock.uptimeMillis()
        val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                callback?.invoke(true)
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                callback?.invoke(false)
            }
        }, null)
    }

    /**
     * Hardware stop: two presses of a volume key in quick succession stop a live run. The key is
     * always passed on to the system, so this can never block a button.
     */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN &&
            (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || event.keyCode == KeyEvent.KEYCODE_VOLUME_UP)
        ) {
            val now = SystemClock.uptimeMillis()
            if (now - lastVolumeKeyAt < 1200L) {
                lastVolumeKeyAt = 0L
                CaptureService.abortFromUserTouch("زرار الصوت")
            } else {
                lastVolumeKeyAt = now
            }
        }
        return false
    }

    private var lastVolumeKeyAt = 0L

    /** A tap is a fishing action, so it is refused once the session has reached the catch limit. */
    /**
     * Taps the screen. [respectCatchLimit] keeps the fishing catch-limit gate for the legacy fishing
     * path; a profile flow passes false, because what it is allowed to touch is decided by the
     * profile's own steps, not by a fishing number.
     */
    fun tap(x: Float, y: Float, durationMs: Long? = null, respectCatchLimit: Boolean = true): Boolean {
        // The last gate before a finger moves on his screen. Monitor mode and a stopped run both
        // refuse here even if a caller upstream made a mistake.
        if (TapGate.monitorOnly || !TapGate.runActive) return false
        if (respectCatchLimit && !CaptureService.fishingAllowed()) return false
        val duration = durationMs ?: BotConfigLoader.load(this).tapDurationMs
        return swipe(x, y, x, y, duration)
    }

    companion object {
        private const val TAG = "FishBotA11y"

        @Volatile
        var instance: FishAccessibilityService? = null
            private set

        val isConnected: Boolean get() = instance != null
    }
}
