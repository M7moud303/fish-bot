package com.fishbot

import com.fishbot.record.LedgerShare
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The day boundary in the file he shares, without a phone.
 *
 * The report is named for today and its per-row section is today's, but its ledger block used to be
 * everything still in the file, so the two halves disagreed about what «today» meant. This is the
 * pure half of the fix: a line's own t= decides which side it lands on, and a line with no readable
 * time is older, never silently today.
 */
class LedgerDayTest {

    private fun line(t: Long?): String =
        (if (t == null) "event=x" else "t=$t event=x") + " step=path-1 attempt=1 outcome=ok"

    @Test
    fun theDayBoundaryIsTheLinesOwnTime() {
        val dayStart = 1_800_000_000_000L
        val lines = listOf(
            line(dayStart - 1),
            line(dayStart),
            line(dayStart + 5),
            line(dayStart + 100),
            line(null)
        )
        val (today, earlier) = LedgerShare.splitByDay(lines, dayStart)
        assertEquals(3, today.size)
        assertEquals(2, earlier)
    }

    @Test
    fun aLineWithNoTimeIsNeverToday() {
        val dayStart = 1_800_000_000_000L
        val (today, earlier) = LedgerShare.splitByDay(listOf(line(null), "t=nonsense event=x"), dayStart)
        assertEquals(0, today.size)
        assertEquals(2, earlier)
    }

    @Test
    fun captureHealthSkipsLinesWithNoFpsAndSaysDashWhenThereAreNone() {
        val none = LedgerShare.captureHealth(
            listOf("t=1 event=x step=p attempt=1 outcome=miss", "t=2 event=x step=p")
        )
        assertEquals("capture —", none)
        val some = LedgerShare.captureHealth(
            listOf(
                "t=1 fps=30.0 screen=1080x2400 cost=12.5 event=x",
                "t=2 fps=60.0 screen=1080x2400 cost=8.0 event=x",
                "t=3 event=x"
            )
        )
        // The line grew the two readings the press budget decides on: how old the frame was, and the
        // phone's temperature. Neither is on these lines, so both are a dash - not a zero.
        assertEquals("capture 30–60 fps · 1080x2400 · cost 8–12.5 ms · age — ms · temp —", some)
    }

    @Test
    fun anUnknownReadingIsNotAZeroAndAZeroIsAReading() {
        // The capture track writes "-" and -1 for "nothing was measured" and a real 0.0 for a
        // capture that was stopped. The first is not evidence and must not print a number; the
        // second is the measurement the line exists for, and must not be turned into a dash.
        val unknown = LedgerShare.captureHealth(
            listOf("t=1 fps=-1 screen=- cost=-1 event=x", "t=2 fps=- screen=- cost=- event=x")
        )
        assertEquals("capture —", unknown)
        val stopped = LedgerShare.captureHealth(
            listOf("t=1 fps=0.0 screen=1080x2400 cost=0.0 event=x")
        )
        assertEquals("capture 0 fps · 1080x2400 · cost 0 ms · age — ms · temp —", stopped)
    }

    @Test
    fun linesAreGroupedByAccountAndOldOnesKeepTheirOwnBlock() {
        val dayStart = 1_800_000_000_000L
        val lines = listOf(
            "t=${dayStart + 1} acct=acct-1 event=x",
            "t=${dayStart + 2} acct=acct-2 event=x",
            "t=${dayStart + 3} acct=acct-1 event=x",
            "t=${dayStart + 4} event=x"
        )
        val (today, _) = LedgerShare.splitByDay(lines, dayStart)
        val groups = LedgerShare.groupByAccount(today)
        assertEquals(3, groups.size)
        assertEquals("acct-1", groups[0].first)
        assertEquals(2, groups[0].second.size)
        assertEquals("acct-2", groups[1].first)
        assertEquals(1, groups[1].second.size)
        // A line with no acct= is kept, in its own unnamed group, never dropped.
        assertEquals("", groups[2].first)
        assertEquals(1, groups[2].second.size)
    }
}
