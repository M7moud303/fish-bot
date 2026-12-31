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

    /**
     * Which book a restart inherits: today's, or the one the writer keyed under the day the window started.
     *
     * The write keys the book by the day the window STARTED, so a farm begun at 23:50 files its 00:05 round under
     * yesterday. Reading only today's key found nothing after the boundary passed, handed back a fresh book, and
     * spent the ceiling twice in one night - on the loop this book exists to bound.
     *
     * The older book is adopted only while it is still inside its own budget. That condition is load-bearing:
     * [resume] keeps the run count after a window is over, so adopting yesterday's book past its budget would
     * swallow today's ceiling instead of restoring yesterday's.
     */
    fun adopt(today: Stored, yesterday: Stored, now: Long, budgetMs: Long): Stored {
        if (today.startedAt > 0L) return today
        return yesterday.takeIf { it.startedAt > 0L && now - it.startedAt in 0 until budgetMs }
            ?: Stored(0, 0L)
    }

    /**
     * The slot one farm's book is kept under: the mode, and the row it plays.
     *
     * Per farm and not per mode, because a mode that holds several farms gives each its own ceiling for the day;
     * and scoped by the mode, because the same row can be a farm of two modes and each of those is its own turn.
     */
    internal fun farmSlot(modeId: String, rowId: String): String = "$modeId~farm~$rowId"

    private const val PREFS = "farm_book"

    /**
     * The key this book is kept under: the mode, the account, and the day the app says it is.
     *
     * The day comes in as a string rather than a moment, because the app's day does not start at local midnight: the
     * caller passes the key `TodaySource` is on, so the ceiling, the marks and the report name one day. Formatted
     * here from a wall-clock moment it was a second calendar - with the hour set to 6, a farm started at 00:30 found a
     * fresh ceiling under the new date while the app still called it the day before, and the same ceiling was spent
     * again when the real day began at 06:00. That is a cap spent twice in one game day, on the loop it exists to
     * bound.
     */
    internal fun key(modeId: String, account: String, day: String): String {
        // The account, because the ceiling is one account's day and the mode id is shared by all of them:
        // the mode content is loaded per account and the ceiling was not, so a farm on account 2 was
        // refused with «خلصت السقف» after account 1 had spent it - and the only advice on that line raised
        // the ceiling for both. Same shape as PlayBudget's day key, which carries the account.
        return "$modeId|$account|$day"
    }

    /**
     * The key before the account was part of it: written by whichever account was active, and unusable.
     *
     * Its day is the same string the current key carries, so the removal targets the one entry a legacy build would
     * have written for this day - and nothing already on his phone is lost by the shape change.
     */
    private fun legacyKey(modeId: String, day: String): String = "$modeId|$day"

    /** What this mode has already done today. Zero runs and no start when it has done nothing. */
    fun read(context: Context, modeId: String, account: String, day: String): Stored {
        if (modeId.isBlank()) return Stored(0, 0L)
        val raw = try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(modeId, account, day), null)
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
    fun write(context: Context, modeId: String, account: String, stored: Stored, day: String) {
        if (modeId.isBlank()) return
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(key(modeId, account, day), "${stored.runs}|${stored.startedAt}")
                // The key from before the account was part of it goes: it was written by whichever
                // account was active, nothing in it says which, and leaving it would let a later read
                // pick up a ceiling that belongs to no one.
                .remove(legacyKey(modeId, day))
                .commit()
        } catch (e: Throwable) {
            // A store that cannot be written is the old behaviour, not a reason to stop the loop.
        }
    }
}
