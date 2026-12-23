package com.fishbot.ui

import android.app.Activity
import android.os.Build
import android.window.OnBackInvokedCallback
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
}
