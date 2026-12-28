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

    /**
     * One line, once per start: the heap this app is given, the heap it asks for, and whether the
     * phone calls itself low on memory.
     *
     * Nothing in this app could answer "what device is this running on", so every memory estimate and
     * every ledger number has been judged against a device that was never measured. The line goes in
     * `log.txt` beside the capture service's own lines, in the same shape, so it is read with them.
     */
    private fun logDevice() {
        try {
            val manager = getSystemService(ACTIVITY_SERVICE) as? android.app.ActivityManager ?: return
            val stamp = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US)
            val line = stamp.format(java.util.Date()) +
                " device: memoryClass ${manager.memoryClass} MB" +
                ", largeMemoryClass ${manager.largeMemoryClass} MB" +
                ", lowRam ${manager.isLowRamDevice}\n"
            java.io.FileOutputStream(java.io.File(filesDir, "log.txt"), true).use {
                it.write(line.toByteArray())
            }
        } catch (e: Throwable) {
            // A diagnostic that breaks the start it is describing is worse than no diagnostic.
        }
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
        // The shipped config merged into his, before anything reads a setting: his own choices stay,
        // and every number this build corrected reaches a phone that had been edited once. Nothing to
        // do on a start where nothing changed, and it never throws into the start.
        runCatching { com.fishbot.store.BotConfigLoader.ensureCurrentConfig(this) }
        // What class of device this is actually running on, in the same log the capture service
        // writes. Every estimate about memory in this app - and every number in the ledger - has been
        // judged against a device nobody has measured: memoryClass is the heap this app is actually
        // given, largeMemoryClass what the manifest's largeHeap asks for, and lowRam is the
        // platform's own verdict on the phone.
        logDevice()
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
