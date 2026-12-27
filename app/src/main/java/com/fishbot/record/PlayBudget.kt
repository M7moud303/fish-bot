package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate

/**
 * How long this app has played today, per account. Measured and shown - never a gate.
 *
 * It counts, and nothing in the app refuses a run because of it. That is deliberate: he waved off the
 * ban worry in his own words, and an app that quietly decides how long he may play his own game is not
 * the app he asked for. The number exists so he can see it, and so the day he wants a cap there is
 * somewhere for his number to go ([BotConfig.dailyBudgetMinutes], which nothing reads yet).
 *
 * Two things about the arithmetic, because both are easy to get wrong and invisible when they are:
 *
 * - A run's minutes are added once. The stamp is zeroed by the count that reads it, so a session that
 *   ends through more than one door - abortRun leads to stopSelf and then onDestroy, and endMode can
 *   run in the same session - cannot count the same minutes twice.
 * - A run that crosses midnight is attributed to the day it ended, because the day key is read when the
 *   run is counted. Splitting one run across two days would put a day boundary in the middle of a
 *   session that nobody can point at, for a number that is only ever read as "how much today".
 */
object PlayBudget {

    private const val PREFS = "fishbot_play"

    /** Keys older than this are dropped on write. A fortnight is enough to see a trend. */
    internal const val KEEP_DAYS = 14

    /** The two things a day holds per account: time, and how many events were played. */
    internal const val UNIT_MS = "ms"
    internal const val UNIT_EVENTS = "events"

    private var prefs: SharedPreferences? = null

    /** When the run playing now began, on the uptime clock; 0 when no run is playing. */
    @Volatile
    private var armedAt = 0L

    private fun prefs(context: Context): SharedPreferences {
        val cached = prefs
        if (cached != null) return cached
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        return p
    }

    /** Today's key for an account, e.g. "2026-12-27.acc1.ms". */
    internal fun keyOf(dayKey: String, accountId: String, unit: String): String =
        "$dayKey.$accountId.$unit"

    /**
     * True when [key] belongs to a day older than [keepDays] before [today].
     *
     * Pure, so the pruning rule can be tested without a phone: a key that is not shaped like a day is
     * left alone rather than deleted, because a key this reader does not understand is not the same
     * thing as a key that is too old.
     */
    internal fun isStale(key: String, today: LocalDate, keepDays: Int = KEEP_DAYS): Boolean {
        val day = key.substringBefore('.')
        val date = runCatching { LocalDate.parse(day) }.getOrNull() ?: return false
        return date.isBefore(today.minusDays(keepDays.toLong()))
    }

    private fun todayKey(context: Context): String = TodaySource.dayKey(context)

    private fun accountId(context: Context): String = AccountStore.active(context)

    /**
     * Starts the play clock, once per run.
     *
     * Called where a run actually begins, never on the frames that keep it going: a stamp reset on
     * every frame would count no minutes at all. The guard is what lets a farm arm it at the start of
     * each round without losing the time the earlier rounds already spent.
     */
    fun armRun(nowMs: Long) {
        if (armedAt == 0L) armedAt = nowMs
    }

    /**
     * Adds this run's time to today, and zeroes the stamp.
     *
     * The zeroing is the whole correctness of the number: a session ends through more than one door -
     * abortRun leads to stopSelf and then onDestroy, and endMode can run in the same session - and each
     * of those calls this. Without it the same minutes are added two or three times.
     */
    fun countRun(context: Context, nowMs: Long) {
        val started = armedAt
        if (started == 0L) return
        armedAt = 0L
        if (nowMs > started) addMs(context, nowMs - started)
    }

    /** Adds a stretch of play to today, for the account that is active now. */
    fun addMs(context: Context, ms: Long) {
        addMsFor(context, todayKey(context), accountId(context), ms)
    }

    /** Counts one played event on today, for the account that is active now. */
    fun addEvent(context: Context) {
        addEventFor(context, todayKey(context), accountId(context))
    }

    /** Whole minutes played today by the active account. A new day reads zero, because the key is new. */
    fun minutesToday(context: Context): Int =
        minutesFor(context, todayKey(context), accountId(context))

    /** Events played today by the active account. */
    fun eventsToday(context: Context): Int =
        eventsFor(context, todayKey(context), accountId(context))

    internal fun addMsFor(context: Context, dayKey: String, account: String, ms: Long) {
        if (ms <= 0L) return
        val p = prefs(context)
        val key = keyOf(dayKey, account, UNIT_MS)
        p.edit().putLong(key, p.getLong(key, 0L) + ms).apply()
        prune(context, p)
    }

    internal fun addEventFor(context: Context, dayKey: String, account: String) {
        val p = prefs(context)
        val key = keyOf(dayKey, account, UNIT_EVENTS)
        p.edit().putInt(key, p.getInt(key, 0) + 1).apply()
        prune(context, p)
    }

    internal fun minutesFor(context: Context, dayKey: String, account: String): Int =
        (prefs(context).getLong(keyOf(dayKey, account, UNIT_MS), 0L) / 60_000L).toInt()

    internal fun eventsFor(context: Context, dayKey: String, account: String): Int =
        prefs(context).getInt(keyOf(dayKey, account, UNIT_EVENTS), 0)

    /** Drops the days that have aged out. Called on every write, so it costs nothing extra. */
    private fun prune(context: Context, p: SharedPreferences) {
        val today = runCatching { LocalDate.parse(todayKey(context)) }.getOrNull() ?: return
        val stale = p.all.keys.filter { isStale(it, today) }
        if (stale.isEmpty()) return
        val e = p.edit()
        for (key in stale) e.remove(key)
        e.apply()
    }
}
