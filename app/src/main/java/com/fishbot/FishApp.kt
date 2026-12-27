package com.fishbot

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.fishbot.ui.NavReadout
import com.fishbot.ui.NavTrace

/**
 * The application object, which exists for one reason: every page change in this app passes through
 * the same two lifecycle moments, and that is where the navigation trace is stitched together.
 *
 * It counts the live windows, names the page that just came to the front, and puts the small
 * readout on it. No page has to know the trace exists.
 */
class FishApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // First, before anything else can throw: a crash before a page exists still leaves its text
        // in the app's own file, so the next launch can say what happened instead of nothing.
        com.fishbot.ui.Crash.install(this)
        NavTrace.install(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, state: Bundle?) {
                NavTrace.onCreated(activity)
            }

            override fun onActivityStarted(activity: Activity) = Unit

            override fun onActivityResumed(activity: Activity) {
                NavTrace.onResumed(activity)
                NavReadout.attach(activity)
            }

            override fun onActivityPaused(activity: Activity) = Unit

            override fun onActivityStopped(activity: Activity) = Unit

            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit

            override fun onActivityDestroyed(activity: Activity) {
                NavTrace.onDestroyed(activity)
            }
        })
    }
}
