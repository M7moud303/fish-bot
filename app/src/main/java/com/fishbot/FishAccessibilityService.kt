package com.fishbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.graphics.PixelFormat
import android.os.Build
import android.graphics.Path
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

class FishAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        enableMotionEvents()
        Log.i(TAG, "FishAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // The bot does not need accessibility events; it only needs to perform gestures.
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

    /**
     * Asks the system to deliver touchscreen motion events to this service while still letting the
     * game receive them, so a recording can see the taps without ever taking one.
     */
    private fun enableMotionEvents() {
        if (Build.VERSION.SDK_INT < 33) return
        try {
            val info = serviceInfo ?: return
            info.flags = info.flags or AccessibilityServiceInfo.FLAG_SEND_MOTION_EVENTS
            info.motionEventSources = android.view.InputDevice.SOURCE_TOUCHSCREEN
            serviceInfo = info
        } catch (e: Throwable) {
            Log.w(TAG, "motion events unavailable: ${e.message}")
        }
    }

    /** Called by the system for every touchscreen event while the sources above are subscribed. */
    override fun onMotionEvent(event: MotionEvent) {
        super.onMotionEvent(event)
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
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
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

    /** A tap is a fishing action, so it is refused once the session has reached the catch limit. */
    /**
     * Taps the screen. [respectCatchLimit] keeps the fishing catch-limit gate for the legacy fishing
     * path; a profile flow passes false, because what it is allowed to touch is decided by the
     * profile's own steps, not by a fishing number.
     */
    fun tap(x: Float, y: Float, durationMs: Long? = null, respectCatchLimit: Boolean = true): Boolean {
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
