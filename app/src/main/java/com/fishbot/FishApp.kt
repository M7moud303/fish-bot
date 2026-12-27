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

    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }

    override fun onCreate() {
        super.onCreate()
        // Before anything else, and flushed straight to disk: a line that says this process got as
        // far as starting. If the app dies without a Java crash, this file is new and the crash file
        // is not - and that is the only way to tell a native death from one our handler can see.
        runCatching {
            val line = System.currentTimeMillis().toString() + " " + versionName()
            val one = java.io.File(filesDir, "boot.txt")
            one.writeText(line)
            getExternalFilesDir(null)?.let { java.io.File(it, "boot.txt").writeText(line) }
        }
        // First of our own code: a crash before a page exists still leaves its text on disk.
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
