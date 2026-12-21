package com.fishbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.util.Log
import android.view.accessibility.AccessibilityEvent

class FishAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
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
