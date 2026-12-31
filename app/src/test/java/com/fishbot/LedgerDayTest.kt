package com.fishbot

import com.fishbot.record.LedgerShare
import com.fishbot.record.RunLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    fun theRunsCarryTheirOwnPressTotal() {
        val dayStart = 1_800_000_000_000L
        val lines = listOf(
            "t=${dayStart + 1} run=start at=${dayStart + 1} id=run-1 acct=a event=row-1 step=path-1 note=",
            "t=${dayStart + 2} run=end at=${dayStart + 2} id=run-1 acct=a presses=7 event=row-1 step=path-1 note=done",
            "t=${dayStart + 3} event=done id=row-1 presses=2 done=true"
        )
        // The run's total and the event's own count are two numbers on purpose: the reader has to be able
        // to tell the run that cost seven from the event that cost two.
        assertEquals("run presses 7 · runs counted 1", LedgerShare.runPresses(lines))
        // The shape gained `finished` when the fail line arrived: done=true on a real line means
        // pressed, so what used to be printed as `pressed` is now the count of events that ended
        // without failing, and `pressed` counts failures too.
        assertEquals("event runs 1 · finished 1 · pressed 1 · zero-press 0", LedgerShare.eventPresses(lines))
        // A run the phone killed leaves a seam with no count: said, not summed as zero.
        val killed = lines + "t=${dayStart + 4} run=end at=${dayStart + 4} id=run-2 acct=a event=row-2 step=path-1 note=killed"
        assertEquals("run presses 7 · runs counted 1 · 1 with no count", LedgerShare.runPresses(killed))
        assertEquals("run presses —", LedgerShare.runPresses(emptyList()))
        // Zero is a measurement, not a missing one: a run that walked the row and pressed nothing has a
        // count, and reading it as "no count" says the app never measured it.
        val zero = lines + "t=${dayStart + 5} run=end at=${dayStart + 5} id=run-3 acct=a presses=0 event=row-3 step=path-1 note=done"
        assertEquals("run presses 7 · runs counted 2", LedgerShare.runPresses(zero))
    }

    @Test
    fun theRunLineSaysHowManyTicketsItRefused() {
        // The end seam has carried refusals= since it was written and no line of the report read it, so the
        // count of near-misses on a ticket went into the ledger on every run and was printed by nothing.
        val dayStart = 1_800_000_000_000L
        val seam = "t=${dayStart + 2} run=end at=${dayStart + 2} id=run-1 acct=a presses=7 refusals=3 event=row-1 step=path-1 note=done"
        assertEquals(
            "run presses 7 · runs counted 1 · refusals 3",
            LedgerShare.runPresses(listOf(seam))
        )
        // A seam from a build that wrote no refusals is not a run that refused nothing: it is a seam with no
        // count, and the line says so instead of printing a zero it never measured.
        val older = "t=${dayStart + 3} run=end at=${dayStart + 3} id=run-2 acct=a presses=2 event=row-2 step=path-1 note=done"
        assertEquals(
            "run presses 9 · runs counted 2 · refusals 3 · 1 with no refusals",
            LedgerShare.runPresses(listOf(seam, older))
        )
        // And a day whose seams carry none keeps the line it had.
        assertEquals("run presses 2 · runs counted 1", LedgerShare.runPresses(listOf(older)))
    }

    @Test
    fun aStageLineIsDatedByItsOwnTime() {
        val dayStart = 1_800_000_000_000L
        val now = com.fishbot.record.RunLedger.stageLine(dayStart + 60_000L, "row-1", "moved", 3)
        assertTrue("the stage line opens with its time, like every other line: $now", now.startsWith("t="))
        val (today, earlier) = LedgerShare.splitByDay(listOf(now), dayStart)
        assertEquals("a stage that closed today belongs to today's block", 1, today.size)
        assertEquals(0, earlier)

        // A line the older build already wrote on his phone: no t= in front, an at= behind.
        val old = "stage=closed at=${dayStart - 60_000L} event=row-1 by=moved hints=3"
        assertEquals(0, LedgerShare.splitByDay(listOf(old), dayStart).first.size)
        assertEquals(1, LedgerShare.splitByDay(listOf(old), dayStart).second)
        val older = "stage=closed at=${dayStart + 60_000L} event=row-1 by=moved hints=3"
        assertEquals("an old-build line from today is still today's", 1, LedgerShare.splitByDay(listOf(older), dayStart).first.size)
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

    @Test
    fun aValueWithASpaceInItIsReadWhole() {
        // The account's default label is «حساب 1». Splitting the line on spaces read both «حساب 1» and
        // «حساب 2» as «حساب», put two accounts in one bucket, and the report printed one count for them
        // while the page he was looking at read the same lines correctly.
        val one = "t=1 run=begin at=1 id=r1 acct=حساب 1 loop=1 temp=ok event=row-1"
        val two = "t=2 run=begin at=2 id=r2 acct=حساب 2 loop=1 temp=ok event=row-2"
        val groups = LedgerShare.groupByAccount(listOf(one, two))
        assertEquals("two accounts, two buckets", 2, groups.size)
        assertEquals("حساب 1", groups[0].first)
        assertEquals("حساب 2", groups[1].first)
        // A key after the value still reads: the value stops at the next key, not at the end.
        val line = "t=1 run=end at=1 id=r1 acct=حساب 1 presses=7 event=row-1 step=path-1 note=done"
        assertEquals(1, LedgerShare.groupByAccount(listOf(line)).size)
        assertEquals("حساب 1", LedgerShare.groupByAccount(listOf(line))[0].first)
    }

    @Test
    fun aLogFileIsSplitByTheDayItsLinesCarry() {
        // log.txt stamps MM-dd and SafetyLog stamps yyyy-MM-dd; both were read whole and counted beside
        // «ledger lines N today», so a whole history read as one day.
        val log = "12-29 23:58:01 start\n12-29 23:59:59 end\n12-30 00:01:02 woke\n12-30 00:02:00 ran"
        val (today, earlier) = LedgerShare.splitLogByDay(log, "2026-12-30", "12-30")
        assertEquals(2, today.size)
        assertEquals(2, earlier.size)
        assertTrue(today[0], today[0].startsWith("12-30 00:01:02"))

        val safety = "2026-12-29 23:00:00 a\n2026-12-30 08:00:00 b"
        val (sToday, sEarlier) = LedgerShare.splitLogByDay(safety, "2026-12-30", "12-30")
        assertEquals(1, sToday.size)
        assertEquals(1, sEarlier.size)
    }

    @Test
    fun theTailOfADayStartsOnAWholeLine() {
        // The cap is 40000 characters on a day whose log can be longer, and a cut at a character takes the
        // stamp off the line it lands in: the first printed line of the section was the tail of a line, so
        // the one thing the section promises - that what is below it is today's - could not be read at its
        // top edge.
        val lines = (1..600).map { "12-30 09:00:00 a log line number " + it }
        val text = lines.joinToString("\n")
        val tail = LedgerShare.tailFromLine(text, 4_000)
        assertTrue("the tail is longer than the cap: " + tail.length, tail.length <= 4_000)
        assertTrue("the tail is not the end of the text", text.endsWith(tail))
        assertTrue(
            "the first line printed has no stamp: [" + tail.lines().first() + "]",
            Regex("^\\d{2}-\\d{2} ").containsMatchIn(tail.lines().first())
        )
        // A cut that already falls on a line start loses nothing.
        val atLine = LedgerShare.tailFromLine("aaa\nbbb\nccc", 7)
        assertEquals("bbb\nccc", atLine)
        // Shorter than the cap is the whole text, and a cap of zero is nothing rather than everything.
        assertEquals(text, LedgerShare.tailFromLine(text, text.length))
        assertEquals("", LedgerShare.tailFromLine(text, 0))
    }

    @Test
    fun aLineWithNoStampBelongsToTheDayAboveIt() {
        // A stack trace has no date of its own, and cutting it into "earlier" would separate it from the
        // line that caused it.
        val log = "12-30 00:01:02 boom\n\tat com.fishbot.Thing.run(Thing.kt:12)"
        val (today, earlier) = LedgerShare.splitLogByDay(log, "2026-12-30", "12-30")
        assertEquals(2, today.size)
        assertEquals(0, earlier.size)
        // Nothing before the first stamp is not known to be today, so it is not counted as today.
        val junk = "device boot\n12-30 00:01:02 a"
        val (t2, e2) = LedgerShare.splitLogByDay(junk, "2026-12-30", "12-30")
        assertEquals(1, t2.size)
        assertEquals(1, e2.size)
    }

    @Test
    fun aMixedCaseKeyDoesNotSwallowTheOneBeforeIt() {
        // The real line shape: pressAgeLine writes `frameAge=`, and with a lowercase-only key class the
        // lookahead took `frame` from it and then needed `=`, found `A`, and answered null for step= on a
        // line that plainly carries it.
        val line = RunLedger.pressAgeLine(1000L, "path-1", 240L, acct = "acc1")
        assertEquals("path-1", LedgerShare.field(line, "step="))
        assertEquals("240", LedgerShare.field(line, "frameAge="))
        // And a value with a space is still read whole.
        val spaced = "t=1 run=begin at=1 id=r1 acct=حساب 1 loop=1 temp=ok event=row-1"
        assertEquals("حساب 1", LedgerShare.field(spaced, "acct="))
        assertEquals("row-1", LedgerShare.field(spaced, "event="))
    }

    @Test
    fun aRowThatSteppedOverStepsSaysSoOnItsOwnLine() {
        // The header counts skipped and no-press and unconfirmed; without these the line under it read 5/7
        // as though it finished, and 7/7 as though a run with no press was fine.
        assertEquals(
            " · عدّى 2 خطوة",
            LedgerShare.runMarks(done = 7, of = 7, skipped = 2, tries = 5, unconfirmed = false, statusUnconfirmed = false)
        )
        assertEquals(
            " · من غير دوس",
            LedgerShare.runMarks(done = 7, of = 7, skipped = 0, tries = 0, unconfirmed = false, statusUnconfirmed = false)
        )
        // Said once, not twice: the line already carries محل نظر through its status.
        assertEquals(
            "",
            LedgerShare.runMarks(done = 7, of = 7, skipped = 0, tries = 3, unconfirmed = true, statusUnconfirmed = true)
        )
        assertEquals(
            " · النهاية مش متأكدة",
            LedgerShare.runMarks(done = 7, of = 7, skipped = 0, tries = 3, unconfirmed = true, statusUnconfirmed = false)
        )
        // A run that did not reach the end is not marked as skipped or pressless: it did not get there.
        assertEquals(
            "",
            LedgerShare.runMarks(done = 3, of = 7, skipped = 0, tries = 4, unconfirmed = false, statusUnconfirmed = false)
        )
    }

    @Test
    fun theSeamCarriesWhatTheRunAskedForAndWhatWasCancelled() {
        val seam = RunLedger.boundaryLine(
            1L, "run-1", RunLedger.BOUNDARY_END, "row-1", "path-1", "done",
            presses = 12, asked = 14, cancelled = 2
        )
        assertTrue(seam, seam.contains(" presses=12 "))
        assertTrue(seam, seam.contains(" asked=14 "))
        assertTrue(seam, seam.contains(" cancelled=2 "))
        assertEquals(
            "run presses 12 · runs counted 1 · asked 14 · cancelled 2",
            LedgerShare.runPresses(listOf(seam))
        )
    }

    @Test
    fun aSeamFromAnOlderBuildSaysNoAskedRatherThanZero() {
        val old = RunLedger.boundaryLine(1L, "run-1", RunLedger.BOUNDARY_END, "row-1", "path-1", "done", presses = 12)
        val line = LedgerShare.runPresses(listOf(old))
        assertEquals("run presses 12 · runs counted 1", line)
        assertTrue("a zero here would be a number it never measured", !line.contains("asked"))
    }
}
