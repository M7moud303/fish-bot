package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import android.content.SharedPreferences
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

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
 * - A run's minutes are cut at the app's day boundary - the hour [FlowPrefs.dayStartHour] names, which is the
 *   boundary [com.fishbot.record.TodaySource] reads - and each day takes a share in proportion to the wall time it
 *   held. Proportional rather than exact, because what the app keeps is a total and two moments, and the minutes of a
 *   run that crossed the boundary cannot be attributed one by one from those. The events counter follows the other
 *   rule: an event counts on the day it finished. The two together are what stop a night that crossed the boundary
 *   from reading «N دقيقة · 0 حدث» about a run that plainly played two events.
 */
object PlayBudget {

    private const val PREFS = "fishbot_play"

    /** Keys older than this are dropped on write. A fortnight is enough to see a trend. */
    internal const val KEEP_DAYS = 14

    /** How many days one run may be split across. A run is minutes long; this is a bound, not a rule. */
    private const val MAX_SPLIT_DAYS = 4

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
     * What a removal does to the day keys, worked out before anything is written.
     *
     * Account ids are positional, so removing one shifts every account above it down a number - and the keys
     * carry that number, so the survivor's minutes sat under a key nothing reads while it read the removed
     * account's numbers: the row on home and the line in the report showed the removed account's minutes on the
     * exact day he was looking, and the orphaned key lived on until the fortnight's prune.
     *
     * [moves] maps an old key to the key it becomes; [dropped] are the removed slot's own keys. A key that is not
     * shaped like a day key, or names a slot above the journal's own count, is left alone: a key this reader does
     * not understand is not the same thing as a key it should rewrite, the same rule [isStale] follows.
     */
    internal data class Renumber(val moves: Map<String, String>, val dropped: Set<String>)

    internal fun renumberKeys(keys: Collection<String>, removed: Int, total: Int): Renumber {
        val moves = LinkedHashMap<String, String>()
        val dropped = LinkedHashSet<String>()
        if (removed < 1 || total < removed) return Renumber(moves, dropped)
        for (key in keys) {
            val parts = key.split('.')
            if (parts.size != 3 || !parts[1].startsWith("acc")) continue
            val index = parts[1].removePrefix("acc").toIntOrNull() ?: continue
            if (parts[1] != "acc$index") continue
            when {
                index == removed -> dropped.add(key)
                // Above the count the journal wrote: not a slot this removal knows about, so not its to move.
                index > total -> Unit
                index > removed -> moves[key] = keyOf(parts[0], "acc${index - 1}", parts[2])
                // Below the removed slot the number does not change.
                else -> Unit
            }
        }
        return Renumber(moves, dropped)
    }

    /**
     * The renumber as data, written down while the removal is still only a plan.
     *
     * The shift cannot be redone from the keys on disk: it is a move, not an absolute value, so a process killed
     * between the journal's delete and the prefs write would leave the journal gone and the shift undone - the
     * survivor reading the removed account's minutes for ever. So the plan is carried in the journal beside the
     * names and the keys, with the values in it, and applying it is the same work whether it happens now or on
     * the next start.
     */
    internal fun plan(context: Context, removed: Int, total: Int): org.json.JSONObject {
        val p = prefs(context)
        val keys = renumberKeys(p.all.keys, removed, total)
        val drop = org.json.JSONArray()
        for (key in keys.dropped) drop.put(key)
        val moves = org.json.JSONArray()
        for ((from, to) in keys.moves) {
            val move = org.json.JSONObject().put("from", from).put("to", to)
            when (val v = p.all[from]) {
                is Long -> move.put("t", "L").put("v", v)
                is Int -> move.put("t", "I").put("v", v)
                is String -> move.put("t", "S").put("v", v)
                // Not moved, not "safe": a value whose type this plan cannot carry stays under its old key while the
                // rest of its slot moves, so the next read of that slot does not find it. PlayBudget writes only Long
                // and Int today, so nothing in these prefs is in that state - but if one ever is, this is the line to
                // teach rather than a promise that it was handled.
                else -> continue
            }
            moves.put(move)
        }
        return org.json.JSONObject().put("drop", drop).put("moves", moves)
    }

    /**
     * Applies a plan written by [plan], and does nothing when there is none.
     *
     * Safe to run twice, and safe to run after a kill: a move whose from-key is already gone writes nothing, so a
     * second pass is a no-op and a pass that was interrupted finishes the rest. A journal written by an older
     * build carries no renumber at all, and this then does nothing - those phones keep the numbers they had.
     */
    fun applyRenumber(context: Context, plan: org.json.JSONObject?) {
        if (plan == null) return
        val p = prefs(context)
        val e = p.edit()
        val drop = plan.optJSONArray("drop") ?: org.json.JSONArray()
        for (i in 0 until drop.length()) {
            val key = drop.optString(i)
            if (key.isNotEmpty()) e.remove(key)
        }
        val moves = plan.optJSONArray("moves") ?: org.json.JSONArray()
        for (i in 0 until moves.length()) {
            val move = moves.optJSONObject(i) ?: continue
            val from = move.optString("from")
            val to = move.optString("to")
            if (from.isEmpty() || to.isEmpty()) continue
            // The from-key is the proof this move has not run yet.
            if (!p.contains(from)) continue
            when (move.optString("t")) {
                "L" -> e.putLong(to, move.optLong("v"))
                "I" -> e.putInt(to, move.optInt("v"))
                "S" -> e.putString(to, move.optString("v"))
            }
            e.remove(from)
        }
        // commit, not apply: this runs in finishPendingRemoval immediately before the journal file is deleted, and
        // the journal is the only thing that could redo the shift. apply() returns before the write reaches the
        // disk, so a kill in that window leaves the plan gone and the moves unwritten - the exact state the plan
        // was written down to prevent, and the one step of that flow that was not durable before the delete:
        // applyJournal, two lines above, commits. A handful of keys on the startup path is the price.
        e.commit()
    }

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
    fun countRun(
        context: Context,
        nowMs: Long,
        awayMs: Long = 0L,
        /**
         * The account the run was playing for, or empty for the active one.
         *
         * The stamp is read at the door that ends the run, and the resolver may have switched the active
         * account while it played - so the minutes landed on the account that did not play while the
         * day's marks and the ledger named the one that did.
         */
        account: String = ""
    ) {
        val started = armedAt
        if (started == 0L) return
        armedAt = 0L
        // Played time, not wall time. This added `nowMs - started`, while the run's own card and both
        // budget checks subtracted the time the world was away - so one run produced two numbers that
        // differed by every pause, and the report he sends carried the larger one.
        val played = RunClock.playedMs(nowMs, started, awayMs)
        if (played <= 0L) return
        val nowWall = System.currentTimeMillis()
        addPlayed(context, nowWall - (nowMs - started), nowWall, played, account)
    }

    /**
     * Adds a run the process did not outlive.
     *
     * The stamp [countRun] reads lives in memory, so a run killed by low memory, an OEM cleaner, a
     * force-stop or a reboot never reaches it and counted as zero - and the runs it dropped are the
     * long ones, so a day with three killed runs read as a quiet day in the file he sends. The run's
     * record holds both ends of it, which is what this reads.
     *
     * [startedWallMs] and [endedWallMs] are wall-clock moments. The span is clamped to the same ceiling
     * the runner enforces, so a clock changed by hand cannot add a week to one run.
     */
    fun addKilledRun(
        context: Context,
        startedWallMs: Long,
        endedWallMs: Long,
        awayMs: Long = 0L,
        teachMs: Long = 0L,
        /**
         * The account the run played for, from the record that survived it.
         *
         * This door runs at the next launch, where the active account is whatever the resolver picked by
         * then - so without this the night's minutes landed on an account that did not play, while every
         * live door already names the one that did. Empty falls back to the active account.
         */
        account: String = ""
    ) {
        if (startedWallMs <= 0L || endedWallMs <= startedWallMs) return
        // The same subtraction every other door makes: the time the phone was away and the time a teach
        // held the screen are not the app playing, and a run he sat through a call with was added whole
        // - landing exactly on the ceiling the clamp below enforces.
        val span = (endedWallMs - startedWallMs - awayMs - teachMs)
            .coerceAtLeast(0L)
            .coerceAtMost(RunClock.RUN_CEILING_MS)
        addPlayed(context, startedWallMs, endedWallMs, span, account)
    }

    /** Adds a run's played time to the days it actually fell in, for the account that is active now. */
    private fun addPlayed(
        context: Context,
        startedWallMs: Long,
        endedWallMs: Long,
        playedMs: Long,
        account: String = ""
    ) {
        if (playedMs <= 0L) return
        val owner = account.ifBlank { accountId(context) }
        // The same hour the app's day starts, from the same setting: with the hour at 6, a run from 05:50 to 06:10
        // put its minutes after 06:00 on the new day's key. Before this the split cut at local midnight while
        // TodaySource had already moved, so the budget and the day the app said it was on disagreed - "played today"
        // under-counted, and yesterday's key took minutes of a day the app had closed.
        val hour = FlowPrefs.dayStartHour(context)
        for ((day, ms) in splitPlayed(startedWallMs, endedWallMs, playedMs) { at -> dayKeyAt(at, hour) }) {
            addMsFor(context, day, owner, ms)
        }
    }

    /**
     * The day key a wall-clock moment falls in, in the phone's own zone - from the hour the app's day starts.
     *
     * [dayStartHour] shifts the instant back before the date is taken, exactly as `TodayClock.read` does, so the
     * budget's days and the days the runner marks rows on are one boundary. 0 is local midnight, which is what
     * every stored key was written under and what the default keeps.
     */
    internal fun dayKeyAt(
        millis: Long,
        dayStartHour: Int = 0,
        zone: ZoneId = ZoneId.systemDefault()
    ): String =
        Instant.ofEpochMilli(millis - dayStartHour.coerceIn(0, 23) * 3_600_000L)
            .atZone(zone).toLocalDate().toString()

    /**
     * The played time of one run, cut at midnight into the days it actually fell in.
     *
     * A run's minutes used to be added once, whole, against the day key read at the moment it ended, so
     * a run from 23:50 to 00:10 put ten minutes of play on today and left yesterday with a run's lines
     * and no minutes beside them. This app runs while he sleeps, so every morning's report starts in
     * the middle of a run: the split is the ordinary case, not an edge.
     *
     * [startedWallMs] and [endedWallMs] are wall-clock moments of one run, [playedMs] is the time it
     * actually played, and [dayKeyOf] turns a moment into its day key - a function rather than a zone,
     * so the rule can be tested without a phone, a timezone or a clock.
     *
     * The two pieces add up to [playedMs] exactly: the last piece is whatever is left rather than a
     * second prorated figure, which is the whole reason this is one function and not two writes.
     *
     * Where a run crosses midnight the share is prorated by wall clock, and that is an approximation,
     * said out loud: the away time is one number for the whole run, not one per minute, so played time
     * is not linear in wall clock. A run that played fifteen minutes and sat through a ten-minute call
     * across midnight gives each day the minutes its share of the wall clock would hold. Nothing better
     * is available from the two moments the app keeps. (Stored as milliseconds and read as whole
     * minutes, so a day's figure can still round down by one minute of its own.)
     */
    internal fun splitPlayed(
        startedWallMs: Long,
        endedWallMs: Long,
        playedMs: Long,
        dayKeyOf: (Long) -> String
    ): List<Pair<String, Long>> {
        if (playedMs <= 0L) return emptyList()
        val wall = endedWallMs - startedWallMs
        if (wall <= 0L) return listOf(dayKeyOf(endedWallMs) to playedMs)
        val out = ArrayList<Pair<String, Long>>(2)
        var cursor = startedWallMs
        var left = playedMs
        var guard = 0
        while (guard++ < MAX_SPLIT_DAYS) {
            val day = dayKeyOf(cursor)
            val boundary = nextDayStart(cursor, endedWallMs, day, dayKeyOf)
            val piece = if (boundary >= endedWallMs) left
            else (playedMs * (boundary - cursor)) / wall
            if (piece > 0L) out.add(day to piece)
            left -= piece
            if (boundary >= endedWallMs) break
            cursor = boundary
        }
        // Only reachable if the guard above ran out on a clock that jumped days; the remainder belongs
        // to the day it ended in rather than nowhere, so the total is never short.
        if (left > 0L) {
            val lastDay = dayKeyOf(endedWallMs)
            val at = out.indexOfLast { it.first == lastDay }
            if (at >= 0) out[at] = lastDay to out[at].second + left else out.add(lastDay to left)
        }
        return out
    }

    /** The first moment after [from] whose day key differs, or [to] when the day holds all the way. */
    private fun nextDayStart(from: Long, to: Long, day: String, dayKeyOf: (Long) -> String): Long {
        if (dayKeyOf(to) == day) return to
        var lo = from
        var hi = to
        while (hi - lo > 1L) {
            val mid = lo + (hi - lo) / 2L
            if (dayKeyOf(mid) == day) lo = mid else hi = mid
        }
        return hi
    }

    /** Adds a stretch of play to today, for the account that is active now. */
    fun addMs(context: Context, ms: Long) {
        addMsFor(context, todayKey(context), accountId(context), ms)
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

    /**
     * Counts one finished event on [dayKey], for [account].
     *
     * The day is the one the event finished on - the caller reads it from the clock, not from the run's
     * pinned day - so an event that started at 23:58 and finished at 00:02 counts on the new day. That is
     * the same rule the minutes follow: [splitPlayed] cuts a run's played time at midnight into the days it
     * fell in, and the page reads both numbers for the clock's today, so the two of them add up about the
     * same night.
     */
    /**
     * Counts one event that has just finished, on the day it finished, for [account].
     *
     * One name for the rule, because it is the rule and not an expression: the day is the clock's, never
     * the run's pinned one - an event that started at 23:58 and finished at 00:02 counts on the new day,
     * the same way [splitPlayed] cuts the run's minutes into the days they fell in. The page reads both
     * numbers for the clock's today, so a night that crossed midnight adds up instead of reading «N دقيقة
     * · 0 حدث» about a run that played two.
     */
    fun addFinishedEvent(context: Context, account: String) {
        addEventFor(context, todayKey(context), account)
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
