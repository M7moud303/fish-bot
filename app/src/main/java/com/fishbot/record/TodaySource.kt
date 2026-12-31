package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import java.time.ZoneId

/**
 * The one place the app asks what today is.
 *
 * [TodayClock] knows the rule; this holds the answer the app is using right now, so the whole app
 * agrees on one day instead of each part formatting its own. It is re-read from the clock rather
 * than kept for the life of the process: a phone that crosses a timezone at midnight, or a clock
 * changed by hand, gets the day it is actually in on the next look.
 *
 * The last reading is also kept on disk, so a restart knows which day it was on and can say that the
 * day changed under it rather than starting blank.
 */
object TodaySource {

    private const val PREFS = "today"
    private const val KEY_DAY = "day"
    private const val KEY_ZONE = "zone"

    /**
     * How long one reading is trusted. Short enough that a midnight or a new timezone is noticed
     * while the bot is running, long enough that the clock is not read on every frame.
     */
    private const val RECHECK_MS = 30_000L

    @Volatile
    private var cached: Today? = null

    @Volatile
    private var checkedAt = 0L

    /** Today, from the reading in use or a fresh one. */
    fun current(context: Context): Today {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val last = cached
        // A clock that moved backwards gives a negative age, and is read again rather than trusted.
        if (last != null && last.zoneId == zone.id && now - checkedAt in 0..RECHECK_MS) return last
        return refresh(context, now, zone).today
    }

    /** The day key the daily progress is kept under: yyyy-MM-dd. */
    fun dayKey(context: Context): String = current(context).dayKey

    /**
     * The day key a moment belongs to - not now, but the run that finished at 01:00 or the frame saved last night.
     *
     * The same boundary [dayKey] uses, from the same hour: [PlayBudget.dayKeyAt] is what the budget, the marks and
     * the report are keyed by, so a page that asks this agrees with all of them instead of formatting the calendar
     * date itself. With the hour at 06:00 a moment at 01:00 is the day before, which is the day every other surface
     * counts it as.
     */
    fun keyAt(context: Context, at: Long): String =
        keyAt(at, FlowPrefs.dayStartHour(context), ZoneId.systemDefault())

    /** The same answer with the hour and zone given, so the rule is checkable without a phone. */
    internal fun keyAt(at: Long, dayStartHour: Int, zone: ZoneId): String =
        PlayBudget.dayKeyAt(at, dayStartHour, zone)

    /**
     * Reads the clock again and says what changed. Called at the start of a run and whenever the
     * reading has gone stale.
     */
    fun refresh(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): DayReading {
        val previous = cached ?: saved(context)
        // The hour the day starts is read here, once per reading, so the marks, the report and the run all agree
        // about which day it is. It is 0 unless he set it: local midnight is what every build before this did.
        val reading = TodayClock.read(nowMillis, zone, previous, FlowPrefs.dayStartHour(context))
        cached = reading.today
        checkedAt = nowMillis
        if (previous == null || previous.dayKey != reading.today.dayKey || previous.zoneId != reading.today.zoneId) {
            save(context, reading.today)
        }
        if (reading.change != DayChange.FIRST && reading.change != DayChange.SAME_DAY) {
            // A day that changed under a run is worth a line in the log: it explains a fresh start
            // better than "the events ran again" does.
            SafetyLog.write(
                context,
                "day: ${reading.today.dayKey} ${reading.today.weekdayName} — ${reading.change} (${reading.today.zoneId})"
            )
        }
        LiveStatus.onDay(reading.today.line)
        return reading
    }

    /** Forgets the reading held in memory. The next ask goes to the clock and to the file. */
    fun forget() {
        cached = null
        checkedAt = 0L
    }

    private fun saved(context: Context): Today? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val day = prefs.getString(KEY_DAY, null) ?: return null
        val zone = prefs.getString(KEY_ZONE, null) ?: return null
        // The saved reading is only ever compared with, so the day it named and the zone it was
        // read in are all that is needed.
        return TodayClock.fromKey(day, zone)
    }

    private fun save(context: Context, today: Today) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DAY, today.dayKey)
            .putString(KEY_ZONE, today.zoneId)
            .apply()
    }
}
