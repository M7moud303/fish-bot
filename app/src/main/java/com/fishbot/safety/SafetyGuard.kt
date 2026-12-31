package com.fishbot.safety

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context

/**
 * Remembers how the last run ended, so a service that keeps coming back after an abnormal stop is
 * not allowed to come back at all.
 *
 * A marker is written when a capture service starts and cleared only when it stops cleanly. If the
 * marker is still there at the next start, the previous run did not stop on its own: that is one
 * abnormal restart. Two in a row puts the app in safe mode, where it refuses to run, releases its
 * overlays and waits for him to clear it by hand.
 */
object SafetyGuard {

    private const val PREFS = "safety"
    private const val KEY_RUNNING = "running_marker"
    private const val KEY_ABNORMAL = "abnormal_restarts"
    private const val KEY_SAFE_MODE = "safe_mode"
    private const val KEY_SAFE_REASON = "safe_reason"
    private const val KEY_STARTED_AT = "started_at"

    /**
     * Whether safe mode has already been left by a safety check that passed, and whether the app has
     * ever armed it alone.
     *
     * CHOSEN is not "he pressed something": the only caller of exitSafeMode is the start gate, and it
     * fires when a safety check passes. It means "this install has been through safe mode and a check
     * since then said the phone was fine", which is why it is cleared on a clean stop: the override
     * covers the stint it belongs to, and the next stint arms fresh. Read any wider and safe mode
     * never arms again for the life of the install.
     */
    private const val KEY_SAFE_CHOSEN = "safe_chosen"
    private const val KEY_SAFE_AUTO = "safe_auto_armed"
    private const val KEY_DEATH = "last_death"

    /**
     * Why the process died the last time it died, as far as the phone will say.
     *
     * [DEATH_CRASH] is the bot misbehaving: an unhandled exception, a native crash, or an ANR. That
     * is the only kind that counts toward the bench, because it is the only kind the app can answer.
     * [DEATH_SYSTEM] is everything else - the low-memory killer, excessive resource use, the freezer,
     * a user stop - and on a phone like his that is what most deaths are. Counting those was the app
     * blaming his memory manager for doing its job: two OS kills in a row put him in safe mode.
     *
     * Below API 30 there is no way to ask why a process died, so nothing is counted there rather than
     * everything. That is the honest answer, not a hole: an unknown cause is not evidence of a fault.
     */
    internal const val DEATH_CRASH = "crash"
    internal const val DEATH_SYSTEM = "system"

    /**
     * A Java crash that was the app running out of room rather than getting something wrong.
     *
     * REASON_CRASH covers an unhandled OutOfMemoryError, and on the weakest phone that is the death the
     * app causes itself. It is not the bot misbehaving - it is the bot running out of memory - so it
     * does not count, and it says so in its own words. The only thing the human-readable description
     * is trusted for is that one phrase; every other reason stays on the numeric code.
     */
    internal const val DEATH_MEMORY = "memory"

    /**
     * The platform's exit reasons this app tells apart, named once so the reading can be tested without Android.
     *
     * They are the platform's own numbers, inlined from [android.app.ApplicationExitInfo] at compile time: a test
     * that had to import that class would not be a pure test, and the numbers are not ours to spell out.
     */
    internal const val EXIT_CRASH = android.app.ApplicationExitInfo.REASON_CRASH
    internal const val EXIT_CRASH_NATIVE = android.app.ApplicationExitInfo.REASON_CRASH_NATIVE
    internal const val EXIT_ANR = android.app.ApplicationExitInfo.REASON_ANR
    internal const val EXIT_LOW_MEMORY = android.app.ApplicationExitInfo.REASON_LOW_MEMORY

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun safeMode(context: Context): Boolean = prefs(context).getBoolean(KEY_SAFE_MODE, false)

    fun safeReason(context: Context): String = prefs(context).getString(KEY_SAFE_REASON, "") ?: ""

    fun abnormalRestarts(context: Context): Int = prefs(context).getInt(KEY_ABNORMAL, 0)

    /** One writer at a time, so two starts can never interleave into a lost marker. */
    private val lock = Any()

    /**
     * Call when the capture service starts. Returns how many abnormal restarts are on record.
     * The read and the write are one transaction: a marker that is read, then overwritten by a
     * second start, is how a crash gets counted as a clean run.
     */
    fun onServiceStart(context: Context): Int = synchronized(lock) {
        val p = prefs(context)
        var abnormal = p.getInt(KEY_ABNORMAL, 0)
        val wasRunning = p.getBoolean(KEY_RUNNING, false)
        var death = ""
        if (wasRunning) {
            death = deathKind(context)
            // Only a death the app caused counts. A kill by the system is the phone working.
            if (death == DEATH_CRASH) abnormal += 1
        }
        p.edit()
            .putInt(KEY_ABNORMAL, abnormal)
            .putBoolean(KEY_RUNNING, true)
            .putString(KEY_DEATH, death)
            .putLong(KEY_STARTED_AT, System.currentTimeMillis())
            .commit()
        abnormal
    }

    /**
     * What the phone says about the process death that left the marker behind.
     *
     * Only the deaths since this run began are looked at: a record from an older launch says nothing
     * about this one, and treating it as this run's would put the app in safe mode for last week.
     */
    private fun deathKind(context: Context): String {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return DEATH_SYSTEM
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
                ?: return DEATH_SYSTEM
            val since = prefs(context).getLong(KEY_STARTED_AT, 0L)
            // The exit record is per package, and this app runs two processes: the launcher's own diagnostic one
            // (`:diag`, so a dying app still has somewhere to say what happened) and this one. The newest record
            // is therefore not necessarily this process's death - a diagnostic process reclaimed after a crash
            // was the newest record, and reading it answered "the system closed it" for a crash, which is a bench
            // that never engages. The main process's own exit, at or after this session's start, is the only one
            // this question is about; sixteen is the platform's own limit on the list it keeps.
            val info = am.getHistoricalProcessExitReasons(context.packageName, 0, 16)
                .firstOrNull { it.processName == context.packageName && it.timestamp >= since }
                ?: return DEATH_SYSTEM
            val description = try { info.description } catch (e: Throwable) { null }
            // Both crash reasons read the description, through one function: a native abort from a failed
            // allocation is a memory death, and on a 2GB phone that is the ordinary way this process dies - the
            // frame listener catches Throwable and checks for OutOfMemoryError itself, so what kills the process is
            // ART aborting a large allocation, which arrives as REASON_CRASH_NATIVE. Read only on REASON_CRASH, two
            // of those counted as crashes and the app told him «وده كان كراش في التطبيق نفسه» - the sentence that
            // sends him re-teaching rows that are fine.
            deathKindOf(info.reason, description)
        } catch (e: Throwable) {
            DEATH_SYSTEM
        }
    }

    /**
     * What he reads when safe mode engages: two lines at most, and it says which kind of death it was.
     *
     * The log line has named the reason since it was written and he never sees it, so a refusal with
     * no explanation is what reached him. If the phone closed the bot, that is said plainly - the
     * answer to it is not "your rows are broken".
     */
    fun safeSentence(context: Context): String =
        when (prefs(context).getString(KEY_DEATH, "")) {
            DEATH_CRASH -> "البوت وقف مرتين من غير ما تطلبه — وده كان كراش في التطبيق نفسه"
            DEATH_SYSTEM -> "البوت وقف مرتين من غير ما تطلبه — وده كان النظام هو اللي قفله، مش خطأ في الصفوف"
            DEATH_MEMORY -> "البوت وقف مرتين من غير ما تطلبه — وده كان التطبيق خلص منه الذاكرة، مش خطأ في الصفوف"
            else -> "البوت وقف مرتين من غير ما تطلبه"
        }

    /** Call from a clean stop: the marker goes away, so the next start is a normal one. */
    fun onCleanStop(context: Context) = synchronized(lock) {
        prefs(context).edit()
            .putBoolean(KEY_RUNNING, false)
            .putInt(KEY_ABNORMAL, 0)
            // And the override with it. Left standing, it outlived every stint: one check that passed
            // once meant safe mode never armed again on that install, and the log went on saying it was
            // his choice when he had never touched it.
            .putBoolean(KEY_SAFE_CHOSEN, false)
            .commit()
        Unit
    }

    /**
     * Puts the app in safe mode, on the disk before this returns.
     *
     * apply() writes in the background, and the state it is writing is the one that stops the bot
     * acting on his account. The start that follows an abnormal stop is exactly when the process is
     * most likely to be killed again, so this uses commit() like the marker above it: a safe mode
     * that a kill can lose is not a safe mode.
     */
    fun enterSafeMode(context: Context, reason: String) = synchronized(lock) {
        prefs(context).edit()
            .putBoolean(KEY_SAFE_MODE, true)
            .putString(KEY_SAFE_REASON, reason)
            .putBoolean(KEY_RUNNING, false)
            .commit()
        Unit
    }

    /** Leaving safe mode is his own act, and it goes to the disk the same way for the same reason. */
    fun exitSafeMode(context: Context) = synchronized(lock) {
        prefs(context).edit()
            .putBoolean(KEY_SAFE_MODE, false)
            // His hand on the switch, written with it: this is the fact the start after a crash reads.
            .putBoolean(KEY_SAFE_CHOSEN, true)
            .putString(KEY_SAFE_REASON, "")
            .putInt(KEY_ABNORMAL, 0)
            .putBoolean(KEY_RUNNING, false)
            .commit()
        Unit
    }

    /**
     * Whether safe mode is on for this start, arming it only when that is the app's to do.
     *
     * Answers true when the switch is already on, and arms it when this install has neither been
     * through safe mode nor armed it before. Answers false when a check has since passed (CHOSEN, for
     * this stint) or when the app already armed it once in it - the caller says which in the log
     * instead of stopping.
     */
    fun armOnItsOwn(context: Context, reason: String): Boolean = synchronized(lock) {
        val p = prefs(context)
        when {
            p.getBoolean(KEY_SAFE_MODE, false) -> true
            p.getBoolean(KEY_SAFE_CHOSEN, false) -> false
            p.getBoolean(KEY_SAFE_AUTO, false) -> false
            else -> {
                p.edit()
                    .putBoolean(KEY_SAFE_MODE, true)
                    .putBoolean(KEY_SAFE_AUTO, true)
                    .putString(KEY_SAFE_REASON, reason)
                    .putBoolean(KEY_RUNNING, false)
                    .commit()
                true
            }
        }
    }
}

/**
 * Whether an exit description is the process running out of room rather than getting something wrong.
 *
 * The three shapes the platform uses: an unhandled Java [OutOfMemoryError], ART's own "out of memory" line, and
 * the native abort message for an allocation that could not be served ("Failed to allocate a 26214412 byte
 * allocation"). Case-insensitive, because the native one is not spelled the Java way.
 *
 * Pure, so the reading can be asserted without a process to kill.
 */
internal fun isOutOfMemory(description: String?): Boolean {
    val text = description?.lowercase() ?: return false
    return "outofmemoryerror" in text || "out of memory" in text || "failed to allocate" in text
}

/**
 * What kind of death an exit record describes.
 *
 * Both crash reasons - the Java one and the native one - are read for the memory phrases, because the death this
 * app actually causes on a small phone is ART aborting an allocation. An ANR is a crash in the app's own terms, and
 * everything else is the system. Anything unrecognised stays a crash exactly as it did before the native branch was
 * read: the change only narrows on evidence.
 *
 * Pure, so all three can be pinned without an exit record.
 */
internal fun deathKindOf(reason: Int, description: String?): String = when (reason) {
    android.app.ApplicationExitInfo.REASON_CRASH,
    android.app.ApplicationExitInfo.REASON_CRASH_NATIVE ->
        if (isOutOfMemory(description)) SafetyGuard.DEATH_MEMORY else SafetyGuard.DEATH_CRASH
    android.app.ApplicationExitInfo.REASON_ANR -> SafetyGuard.DEATH_CRASH
    else -> SafetyGuard.DEATH_SYSTEM
}
