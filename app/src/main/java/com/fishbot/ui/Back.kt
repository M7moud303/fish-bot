package com.fishbot.ui

import android.app.Activity
import android.os.Build
import android.window.OnBackInvokedDispatcher

/**
 * The way back, on the platform's own dispatcher.
 *
 * Android 13 and up routes the back gesture through [OnBackInvokedDispatcher], and that is what lets
 * the system play the soft Predictive Back motion instead of cutting to the previous screen. This app
 * has no AndroidX, so the dispatcher here is the platform one - the same thing the AndroidX
 * OnBackPressedDispatcher registers with - and every page keeps its old onBackPressed for the
 * versions below 33, where the platform does not have the callback at all.
 *
 * The order is the same on every page: an open dialog or panel closes first (the dialog owns its own
 * back), then a sub-screen returns to home, then home lets the app exit.
 */
object Back {

    /** Registers the page's own back action with the system, where the system supports it. */
    fun install(activity: Activity, onBack: () -> Unit) {
        if (Build.VERSION.SDK_INT < 33) return
        try {
            activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) { onBack() }
        } catch (e: Throwable) {
            // A device that refuses the registration still has onBackPressed, which every page keeps.
        }
    }
}
