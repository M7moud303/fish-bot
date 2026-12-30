package com.fishbot

import com.fishbot.record.LedgerShare
import com.fishbot.record.Match
import com.fishbot.record.RunLedger
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The day's lines when a run died on one build and its record cannot say which.
 *
 * The record is the only thing a killed run leaves, and a record written before `Record.build` existed
 * parses it as "". The seam that closes that run is written at the next launch, so the build in hand is
 * the one installed since - and a run that was killed by the install itself is the first data point after
 * every update, which is the one he reads to judge the update. The seam must then name no build at all:
 * the run's begin seam names the one it ran on, and the report keeps a seam with no build with the run it
 * closes. Filling it with the build in hand moves the death, and every later line of the day, under a
 * build that never ran it.
 */
class BuildSeamTest {

    private fun seam(kind: String, build: String) = RunLedger.boundaryLine(
        at = if (kind == RunLedger.BOUNDARY_START) 100L else 200L,
        runId = "run-1",
        kind = kind,
        event = "rowpath:e1",
        step = "s1",
        note = "",
        acct = "acct-A",
        build = build,
        began = if (kind == RunLedger.BOUNDARY_START) 0L else 90L,
        last = if (kind == RunLedger.BOUNDARY_START) 0L else 150L
    )

    private fun attempt() = RunLedger.line(
        at = 160L,
        event = "rowpath:e1",
        step = "s1",
        attempt = 1,
        match = Match(10, 20, 30, 40, 0.71, 0.2, templateScale = 1f),
        threshold = 0.86,
        waitedMs = 900,
        outcome = "timeout"
    )

    @Test
    fun aKilledSeamWithNoBuildStaysWithTheRunItsBeginNames() {
        val lines = listOf(
            seam(RunLedger.BOUNDARY_START, "A"),
            // What the killed door passes for a record written before the field existed.
            seam(RunLedger.BOUNDARY_KILLED, ""),
            attempt()
        )
        val groups = LedgerShare.groupByBuild(lines)
        assertEquals("A", groups.joinToString(",") { it.first })
        assertEquals(3, groups[0].second.size)
        // And the line itself names no build, so a reader that looks only at the seam is not told one.
        assertEquals(false, lines[1].contains("build="))
    }

    @Test
    fun aKilledSeamThatNamesABuildStartsTheRunUnderIt() {
        // The other half of the same rule: when the record does know the build, the seam says it and the
        // lines after it belong to that build - not to the one the previous run began on.
        val groups = LedgerShare.groupByBuild(
            listOf(
                seam(RunLedger.BOUNDARY_START, "A"),
                seam(RunLedger.BOUNDARY_KILLED, "B"),
                attempt()
            )
        )
        assertEquals("A,B", groups.joinToString(",") { it.first })
        assertEquals(1, groups[0].second.size)
        assertEquals(2, groups[1].second.size)
    }
}
