package com.fishbot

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

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun safeMode(context: Context): Boolean = prefs(context).getBoolean(KEY_SAFE_MODE, false)

    fun safeReason(context: Context): String = prefs(context).getString(KEY_SAFE_REASON, "") ?: ""

    fun abnormalRestarts(context: Context): Int = prefs(context).getInt(KEY_ABNORMAL, 0)

    /** Call when the capture service starts. Returns how many abnormal restarts are on record. */
    fun onServiceStart(context: Context): Int {
        val p = prefs(context)
        var abnormal = p.getInt(KEY_ABNORMAL, 0)
        if (p.getBoolean(KEY_RUNNING, false)) {
            abnormal += 1
            p.edit().putInt(KEY_ABNORMAL, abnormal).apply()
        }
        p.edit().putBoolean(KEY_RUNNING, true).apply()
        return abnormal
    }

    /** Call from a clean stop: the marker goes away, so the next start is a normal one. */
    fun onCleanStop(context: Context) {
        prefs(context).edit().putBoolean(KEY_RUNNING, false).putInt(KEY_ABNORMAL, 0).apply()
    }

    fun enterSafeMode(context: Context, reason: String) {
        prefs(context).edit()
            .putBoolean(KEY_SAFE_MODE, true)
            .putString(KEY_SAFE_REASON, reason)
            .putBoolean(KEY_RUNNING, false)
            .apply()
    }

    fun exitSafeMode(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_SAFE_MODE, false)
            .putString(KEY_SAFE_REASON, "")
            .putInt(KEY_ABNORMAL, 0)
            .putBoolean(KEY_RUNNING, false)
            .apply()
    }
}
