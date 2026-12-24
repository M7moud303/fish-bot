package com.fishbot.ui

import android.app.Activity
import android.os.Build
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

/**
 * The way back, on the platform's own dispatcher.
 *
 * Android 13 and up routes the back gesture through [OnBackInvokedDispatcher], and that is what lets
 * the system play the soft Predictive Back motion instead of cutting to the previous screen. This app
 * has no AndroidX, so the dispatcher here is the platform one - the same thing the AndroidX
 * OnBackPressedDispatcher registers with.
 *
 * Every page registers here. The activities that host them do not override onBackPressed any more:
 * with enableOnBackInvokedCallback set the framework does not call that override on 13 and up, so it
 * was a route that only existed below 13 - and below 13 the platform finishes the window itself,
 * which is where the pages' back ends anyway.
 *
 * [install] hands back the function that removes the callback again. A page that registers and never
 * removes leaks the callback onto a dispatcher that outlives it, and the next registration on the
 * same dispatcher throws. Nothing here swallows errors: a registration that fails is a bug in the
 * page, and it must be visible rather than silently leaving the page without a back route.
 */
object Back {

    /** Registers the page's own back action. Returns the call that removes it again. */
    fun install(activity: Activity, onBack: () -> Unit): () -> Unit {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return {}
        val dispatcher = activity.onBackInvokedDispatcher
        val callback = OnBackInvokedCallback { onBack() }
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
        return { dispatcher.unregisterOnBackInvokedCallback(callback) }
    }

    /**
     * Registers a back action that follows the gesture instead of only answering it.
     *
     * From Android 14 the platform hands the gesture over frame by frame: [onProgress] gets a 0..1
     * for where the finger has got to, [onBack] fires when it commits and [onCancel] when it goes
     * back. Without this the app only hears the commit, so the page it is leaving cannot travel
     * with the finger and appears where it should have slid - which is what the edge swipe looks
     * like on a phone where the platform owns it.
     *
     * Android 13 has the dispatcher but not the frame-by-frame callback, so there only [onBack] is
     * called; below 13 nothing is registered and the platform finishes the window itself, which is
     * where the pages' back ends anyway.
     *
     * One owner: while this callback is live the platform has the finger, so a page that also reads
     * touches must not claim the same gesture. That is the caller's job, and the deck does it - it
     * refuses to intercept while a preview is running.
     */
    fun install(
        activity: Activity,
        onProgress: (Float) -> Unit,
        onCancel: () -> Unit,
        onBack: () -> Unit
    ): () -> Unit {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return {}
        val dispatcher = activity.onBackInvokedDispatcher
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val callback = OnBackInvokedCallback { onBack() }
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
            return { dispatcher.unregisterOnBackInvokedCallback(callback) }
        }
        val callback = object : OnBackAnimationCallback {
            override fun onBackStarted(backEvent: BackEvent) {
                onProgress(0f)
            }

            override fun onBackProgressed(backEvent: BackEvent) {
                onProgress(backEvent.progress.coerceIn(0f, 1f))
            }

            override fun onBackCancelled() {
                onCancel()
            }

            override fun onBackInvoked() {
                onBack()
            }
        }
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
        return { dispatcher.unregisterOnBackInvokedCallback(callback) }
    }
}
