package com.fishbot.record

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The farm's ceiling and its hour, kept where a restart can find them.
 *
 * The ceiling and the budget are the only things bounding what an unattended loop spends, because a
 * repeated run spends an attempt and attempts cost gems: the used-up picture is optional - a row with
 * none taught has no game-side stop at all - and PlayBudget is measured and shown, never a gate. Both
 * numbers lived in memory on the Farm object, so any restart of the service began at run 1 with a
 * fresh hour, and `SystemClock.elapsedRealtime()` is time since boot, so a reboot did the same without
 * a kill. A ceiling that resets whenever the OS kills the app does not bound anything.
 *
 * So the meaning changes, and it is the meaning the loop's own comment already claimed: thirty runs of
 * that mode per day, not thirty per farm. The day rolls over on its own, because the key carries it.
 */
object FarmBook {

    /** What a farm inherits: how many runs of this mode today, and when the hour started. */
    data class Stored(val runs: Int, val startedAt: Long)

    /**
     * What a restart inherits, as arithmetic rather than as a decision.
     *
     * A stored run count is carried forward, so a kill does not hand him a fresh ceiling. An hour that
     * has already run out is a new hour: it used to come back as spent, which meant a farm that stopped
     * early could not be started again the same day - he started it at 16:00 after four rounds at 14:00
     * and read «خلصت السقف بتاع التطبيق: 30/30 لفة» about four rounds of thirty, and because the count
     * was set to the ceiling the line read ceiling/ceiling whatever he set it to, so its own advice
     * could not work. The day's count is the bound that actually protects him, and it is kept.
     */
    fun resume(stored: Stored, now: Long, ceiling: Int, budgetMs: Long): Stored {
        if (ceiling <= 0) return Stored(0, now)
        if (stored.startedAt <= 0L) return Stored(0, now)
        val runs = stored.runs.coerceIn(0, ceiling)
        val inside = now >= stored.startedAt && now - stored.startedAt < budgetMs
        return if (inside) Stored(runs, stored.startedAt) else Stored(runs, now)
    }

    private const val PREFS = "farm_book"

    /**
     * The day the book is kept for, as a calendar date.
     *
     * [now] has to be wall clock. The caller passed `SystemClock.elapsedRealtime()` - time since boot -
     * so this was never a calendar day: it rolled over every 24 hours of uptime, shifted by the
     * timezone, and a reboot sent it backwards to a key that could already hold the day's ceiling.
     */
    internal fun key(modeId: String, now: Long): String {
        val day = try {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        } catch (e: Throwable) {
            ""
        }
        return "$modeId|$day"
    }

    /** What this mode has already done today. Zero runs and no start when it has done nothing. */
    fun read(context: Context, modeId: String, now: Long): Stored {
        if (modeId.isBlank()) return Stored(0, 0L)
        val raw = try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(modeId, now), null)
        } catch (e: Throwable) {
            null
        } ?: return Stored(0, 0L)
        val parts = raw.split('|')
        if (parts.size != 2) return Stored(0, 0L)
        return Stored(
            runs = parts[0].toIntOrNull() ?: 0,
            startedAt = parts[1].toLongOrNull() ?: 0L
        )
    }

    /** Writes the loop's own count back, so the next start of this mode inherits it. */
    fun write(context: Context, modeId: String, stored: Stored, now: Long) {
        if (modeId.isBlank()) return
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(key(modeId, now), "${stored.runs}|${stored.startedAt}")
                .commit()
        } catch (e: Throwable) {
            // A store that cannot be written is the old behaviour, not a reason to stop the loop.
        }
    }
}
