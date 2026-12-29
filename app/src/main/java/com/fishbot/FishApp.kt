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

    /**
     * Whether this is the app's own process, and not the launcher's diagnostic one.
     *
     * The launcher runs in `:diag`, so a dying app still has somewhere to say what happened - which means this
     * Application exists twice, and the boot line below is read by that process to answer one question: did the
     * app itself get as far as starting? A diagnostic process that wrote the line too answered it with its own
     * start, every time: «اتقفل قبل ما يسجّل إنه بدأ» could never be said, and the line that was said carried the
     * diagnostic process's clock instead of the app's.
     *
     * getProcessName is API 28; below it the platform's own file answers the same question.
     */
    private fun isTheAppProcess(): Boolean = try {
        if (android.os.Build.VERSION.SDK_INT >= 28) getProcessName() == packageName
        else java.io.File("/proc/self/cmdline").readText().trim('\u0000').trim() == packageName
    } catch (e: Throwable) {
        true
    }

    override fun onCreate() {
        super.onCreate()
        // The app log's one context, set in the process that always runs: the capture service is
        // START_STICKY and comes back without any activity, and before this the experience lens wrote
        // nothing for exactly those sessions - the ones he would want to send.
        com.fishbot.record.AppLog.init(this)
        // A teaching session is a live recording, and a recording does not survive the process that was
        // making it. Left standing, the flag refuses every new event with a sentence about a session
        // that is not running - which is what «بكتب الاسم ومش بيتسجل» looks like from his side.
        com.fishbot.record.EventRecorder.forgetSession()
        // Before anything else, and flushed straight to disk: a line that says the app got as far as
        // starting. If it dies without a Java crash, this file is new and the crash file is not - and
        // that is the only way to tell a native death from one our handler can see. Only the app's own
        // process writes it: see isTheAppProcess.
        runCatching {
            if (isTheAppProcess()) {
                val line = System.currentTimeMillis().toString() + " " + versionName()
                val one = java.io.File(filesDir, "boot.txt")
                one.writeText(line)
                getExternalFilesDir(null)?.let { java.io.File(it, "boot.txt").writeText(line) }
            }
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
