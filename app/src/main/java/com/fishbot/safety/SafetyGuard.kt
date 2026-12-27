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
        if (wasRunning) abnormal += 1
        p.edit()
            .putInt(KEY_ABNORMAL, abnormal)
            .putBoolean(KEY_RUNNING, true)
            .commit()
        abnormal
    }

    /** Call from a clean stop: the marker goes away, so the next start is a normal one. */
    fun onCleanStop(context: Context) = synchronized(lock) {
        prefs(context).edit().putBoolean(KEY_RUNNING, false).putInt(KEY_ABNORMAL, 0).commit()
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
            .putString(KEY_SAFE_REASON, "")
            .putInt(KEY_ABNORMAL, 0)
            .putBoolean(KEY_RUNNING, false)
            .commit()
        Unit
    }
}
