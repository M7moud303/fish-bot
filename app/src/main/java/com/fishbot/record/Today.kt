package com.fishbot.record

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * What today is, as one fact the bot holds.
 *
 * Some of what the game does depends on the date: the events window is different on a different
 * day, and what was done is done for that day and not the next one. That makes "today" something
 * the app must be able to state, not something each part works out for itself from a formatter and
 * whatever the phone's clock happened to say.
 *
 * It is read from the clock every time it is asked for, never cached into a variable that outlives
 * a midnight, and it names the zone it was read in. So a phone that travels, or a clock that is
 * changed by hand, gets the day it is actually in rather than the day it was in when the app
 * started - and the change is reported rather than hidden, because a day that changed under a run
 * is worth saying out loud.
 *
 * Nothing here schedules anything and nothing is filtered by day. The date is a fact the bot holds;
 * what uses it is whatever in the game depends on it.
 */
data class Today(
    /** yyyy-MM-dd, the same shape the daily progress keys already use. */
    val dayKey: String,
    val date: LocalDate,
    /** 1 = Monday .. 7 = Sunday, the ISO numbering. */
    val weekday: Int,
    val weekdayName: String,
    val monthName: String,
    /** The zone the date was read in, so a reading can be compared with the next one. */
    val zoneId: String,
    /** The clock reading this came from. */
    val atMillis: Long
) {
    /** One line for the status area: what day the bot believes it is. */
    val line: String get() = "اليوم: $weekdayName ${date.dayOfMonth} $monthName ${date.year}"
}

/** What changed between the last reading and this one. */
enum class DayChange {
    /** Nothing was known before this reading. */
    FIRST,

    SAME_DAY,

    /** The date moved forward, as it does at midnight. */
    NEW_DAY,

    /** The date moved backwards: a clock set back by hand, or a flight west. */
    BACK_A_DAY,

    /**
     * The phone is in another zone than it was. The date may or may not have changed with it; the
     * [Today.dayKey] is the day in the new zone either way.
     */
    ZONE_CHANGED
}

data class DayReading(val today: Today, val change: DayChange)

object TodayClock {

    private val WEEKDAYS = listOf(
        "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد"
    )

    private val MONTHS = listOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
    )

    /**
     * Today, read from [nowMillis] in [zone], compared with the last reading.
     *
     * The zone comes in as an argument rather than being read here, so a reading can be produced for
     * a phone that is somewhere else without moving this phone, and so the comparison is a fact
     * about two readings rather than about when they happened to be taken.
     */
    fun read(nowMillis: Long, zone: ZoneId, previous: Today?, dayStartHour: Int = 0): DayReading {
        // The day starts at [dayStartHour] local time, not at midnight. The game's day starts at its own server
        // reset, which is hours away from local midnight: between the two, every row that was «تم» flipped back to
        // «لسه», the nightly run replayed the same content for nothing, and the cap was spent on a game day that had
        // not begun. Shifting the instant back by the hour before taking the date is what moves the boundary; 0 is
        // midnight, which is exactly what every stored day key was written under.
        val shifted = nowMillis - dayStartHour.coerceIn(0, 23) * 3_600_000L
        val date = Instant.ofEpochMilli(shifted).atZone(zone).toLocalDate()
        val today = Today(
            dayKey = date.toString(),
            date = date,
            weekday = date.dayOfWeek.value,
            weekdayName = WEEKDAYS[date.dayOfWeek.value - 1],
            monthName = MONTHS[date.monthValue - 1],
            zoneId = zone.id,
            atMillis = nowMillis
        )
        val change = when {
            previous == null -> DayChange.FIRST
            previous.zoneId != today.zoneId -> DayChange.ZONE_CHANGED
            previous.dayKey == today.dayKey -> DayChange.SAME_DAY
            today.date.isAfter(previous.date) -> DayChange.NEW_DAY
            else -> DayChange.BACK_A_DAY
        }
        return DayReading(today, change)
    }

    /** Today with nothing to compare against. */
    fun of(nowMillis: Long, zone: ZoneId, dayStartHour: Int = 0): Today =
        read(nowMillis, zone, null, dayStartHour).today

    /**
     * A reading rebuilt from a stored day key and zone, for comparing the next reading with the last
     * one the app knew - across a restart, when there is no reading in memory to compare with.
     */
    fun fromKey(dayKey: String, zoneId: String): Today? = try {
        val date = LocalDate.parse(dayKey)
        val zone = ZoneId.of(zoneId)
        Today(
            dayKey = date.toString(),
            date = date,
            weekday = date.dayOfWeek.value,
            weekdayName = WEEKDAYS[date.dayOfWeek.value - 1],
            monthName = MONTHS[date.monthValue - 1],
            zoneId = zone.id,
            atMillis = 0L
        )
    } catch (e: Exception) {
        null
    }
}
