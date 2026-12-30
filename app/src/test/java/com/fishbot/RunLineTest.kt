package com.fishbot

import com.fishbot.record.RunLine
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The row line in the report that leaves the phone, read the way a person reads it.
 *
 * The card and this line show the same run, so they must not disagree: the time as a clock, the
 * duration as minutes and seconds, and the first-try count as «مش مقيس» when nothing was scored.
 */
class RunLineTest {

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            set(year, month - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun aRunTodayIsTheClockTheCountAndTheDuration() {
        val now = at(2026, 12, 28, 22, 30)
        val ran = at(2026, 12, 28, 21, 40)
        assertEquals(
            "last 21:40 · 3/4 · 6:52 · 2 من أول مرة",
            RunLine.of(at = ran, now = now, done = 3, of = 4, ms = 412_345L, first = 2)
        )
    }

    @Test
    fun aRunFromAnEarlierDayCarriesItsDate() {
        val now = at(2026, 12, 28, 22, 30)
        val ran = at(2026, 12, 27, 23, 5)
        // «مش مقيس» is for a run that scored nothing at all. This one recorded a step and none of them
        // first time, which is a measured zero - 6672febe made the count say the difference.
        assertEquals(
            "last 23:05 27/12 · 1/4 · 0:09 · 0 من أول مرة",
            RunLine.of(at = ran, now = now, done = 1, of = 4, ms = 9_000L, first = 0)
        )
    }

    @Test
    fun aRunThatEndedBeforeAnyStepWasScoredSaysSoInsteadOfZero() {
        val now = at(2026, 12, 28, 22, 30)
        val ran = at(2026, 12, 28, 22, 1)
        val line = RunLine.of(at = ran, now = now, done = 0, of = 4, ms = 1_500L, first = 0)
        assertEquals("last 22:01 · 0/4 · 0:01 · مش مقيس", line)
        // The misreading this line used to invite, kept as an assertion: never the bare zero.
        assert(!line.contains("first 0")) { "the file must not say a first-try count of zero" }
    }

    @Test
    fun anUnmeasuredDurationIsADashNotZero() {
        val now = at(2026, 12, 28, 22, 30)
        val ran = at(2026, 12, 28, 21, 0)
        assertEquals(
            "last 21:00 · 2/2 · — · 2 من أول مرة",
            RunLine.of(at = ran, now = now, done = 2, of = 2, ms = 0L, first = 2)
        )
    }
}
