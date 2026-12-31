package com.fishbot

import com.fishbot.record.DayChange
import com.fishbot.record.TodayClock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one notion of today: the date, the day of the week, and what it does when the phone is in
 * another zone or its clock is moved.
 */
class TodayTest {

    private val cairo: ZoneId = ZoneId.of("Africa/Cairo")
    private val tokyo: ZoneId = ZoneId.of("Asia/Tokyo")
    private val utc: ZoneId = ZoneId.of("UTC")

    private fun at(zone: ZoneId, date: String, hour: Int = 12): Long =
        LocalDateTime.parse("${date}T%02d:00:00".format(hour)).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun todayCarriesTheDateAndTheDayOfTheWeek() {
        val today = TodayClock.of(at(cairo, "2026-12-24"), cairo)
        assertEquals("2026-12-24", today.dayKey)
        assertEquals(LocalDate.of(2026, 12, 24), today.date)
        assertEquals(4, today.weekday)
        assertEquals("الخميس", today.weekdayName)
        assertEquals("ديسمبر", today.monthName)
        assertEquals("Africa/Cairo", today.zoneId)
    }

    @Test
    fun theStatusLineReadsAsADayHeWouldSay() {
        assertEquals(
            "اليوم: الخميس 24 ديسمبر 2026",
            TodayClock.of(at(cairo, "2026-12-24"), cairo).line
        )
    }

    @Test
    fun midnightIsANewDay() {
        val before = TodayClock.of(at(cairo, "2026-12-24", hour = 23), cairo)
        val after = TodayClock.read(at(cairo, "2026-12-25", hour = 0), cairo, before)
        assertEquals(DayChange.NEW_DAY, after.change)
        assertEquals("2026-12-25", after.today.dayKey)
        assertEquals("الجمعة", after.today.weekdayName)
    }

    @Test
    fun theSameDayIsNotAChange() {
        val morning = TodayClock.of(at(cairo, "2026-12-24", hour = 8), cairo)
        val evening = TodayClock.read(at(cairo, "2026-12-24", hour = 22), cairo, morning)
        assertEquals(DayChange.SAME_DAY, evening.change)
        assertEquals(morning.dayKey, evening.today.dayKey)
    }

    @Test
    fun aPhoneThatTravelsEastGetsTheDayItIsActuallyIn() {
        // 23:00 in Cairo on the 24th is already 06:00 on the 25th in Tokyo. The reading is the
        // day in the zone it was taken in, and it says the zone moved rather than pretending the
        // date simply rolled over.
        val cairoReading = TodayClock.of(at(cairo, "2026-12-24", hour = 23), cairo)
        val tokyoReading = TodayClock.read(at(cairo, "2026-12-24", hour = 23), tokyo, cairoReading)
        assertEquals(DayChange.ZONE_CHANGED, tokyoReading.change)
        assertEquals("2026-12-25", tokyoReading.today.dayKey)
        assertEquals("Asia/Tokyo", tokyoReading.today.zoneId)
    }

    @Test
    fun aPhoneThatTravelsWestCanLandOnTheDayBefore() {
        val cairoReading = TodayClock.of(at(cairo, "2026-12-24", hour = 1), cairo)
        val utcReading = TodayClock.read(at(cairo, "2026-12-24", hour = 1), utc, cairoReading)
        assertEquals(DayChange.ZONE_CHANGED, utcReading.change)
        assertEquals("2026-12-23", utcReading.today.dayKey)
    }

    @Test
    fun aClockSetBackByHandIsReportedNotHidden() {
        val today = TodayClock.of(at(cairo, "2026-12-24", hour = 20), cairo)
        val back = TodayClock.read(at(cairo, "2026-12-23", hour = 20), cairo, today)
        assertEquals(DayChange.BACK_A_DAY, back.change)
        assertEquals("2026-12-23", back.today.dayKey)
    }

    @Test
    fun theFirstReadingHasNothingToCompareWith() {
        assertEquals(DayChange.FIRST, TodayClock.read(at(utc, "2026-06-15"), utc, null).change)
        assertEquals(1, TodayClock.of(at(utc, "2026-06-15"), utc).weekday)
    }

    @Test
    fun theZoneOffsetItselfDecidesWhichDayItIs() {
        // One instant, two zones, two different dates: the date is a fact about the zone as much as
        // about the clock, which is why the zone is carried with it.
        val instant = at(cairo, "2026-12-24", hour = 23)
        assertEquals("2026-12-24", TodayClock.of(instant, cairo).dayKey)
        assertEquals("2026-12-25", TodayClock.of(instant, tokyo).dayKey)
        assertTrue(TodayClock.of(instant, ZoneOffset.UTC).dayKey == "2026-12-24")
    }

    @Test
    fun theDayCanStartAtAnHourHeSets() {
        // The game's day starts at its own server reset, not at local midnight. With the hour set to 6, a run at
        // 02:00 is still the day before - so the rows he already finished do not flip back to «لسه» and the nightly
        // run does not replay them.
        assertEquals("2026-12-23", TodayClock.of(at(cairo, "2026-12-24", hour = 2), cairo, dayStartHour = 6).dayKey)
        assertEquals("2026-12-24", TodayClock.of(at(cairo, "2026-12-24", hour = 7), cairo, dayStartHour = 6).dayKey)
        // At the boundary itself the new day has begun.
        assertEquals("2026-12-24", TodayClock.of(at(cairo, "2026-12-24", hour = 6), cairo, dayStartHour = 6).dayKey)
    }

    @Test
    fun zeroIsTheMidnightEveryBuildBeforeThisUsed() {
        // The default, and what a phone that never sets the hour gets: the same answer as no argument at all.
        val instant = at(cairo, "2026-12-24", hour = 2)
        assertEquals("2026-12-24", TodayClock.of(instant, cairo).dayKey)
        assertEquals(TodayClock.of(instant, cairo).dayKey, TodayClock.of(instant, cairo, dayStartHour = 0).dayKey)
        // And the change it reports is still a day change at the shifted boundary, not a zone change.
        val before = TodayClock.of(at(cairo, "2026-12-23", hour = 23), cairo, dayStartHour = 6)
        val after = TodayClock.read(at(cairo, "2026-12-24", hour = 6), cairo, before, dayStartHour = 6)
        assertEquals(DayChange.NEW_DAY, after.change)
        assertEquals("2026-12-24", after.today.dayKey)
    }
}
