package com.fishbot

import com.fishbot.record.LedgerShare
import com.fishbot.record.RunLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The end seam carries the phone's temperature as the run closed.
 *
 * The begin seam has carried one since it was written and the end seam did not, so a run that heated up
 * twenty minutes in showed only its coolest reading - and the report printed every temp= of the day as one
 * spread, which is a range of the first minute and the last minute of a run.
 */
class LedgerEndTempTest {

    @Test
    fun theEndSeamWritesTheTemperatureItWasGiven() {
        val line = RunLedger.boundaryLine(
            1_000L, "run-1", RunLedger.BOUNDARY_END, "event", "step-1", "stopped",
            temp = "38.5"
        )
        assertTrue("the end seam carries its own reading: " + line, line.contains(" temp=38.5"))
    }

    @Test
    fun aDoorWithNoReadingWritesNoField() {
        // Empty is "this door has no reading", which is not the same as "unknown": a seam that never
        // measured one must not look like a phone that reported nothing.
        val line = RunLedger.boundaryLine(
            1_000L, "run-1", RunLedger.BOUNDARY_END, "event", "step-1", "stopped"
        )
        assertFalse(line, line.contains(" temp="))
    }

    @Test
    fun theReportNamesWhereEachReadingCameFrom() {
        val begin = RunLedger.beginLine(1_000L, "event", 1, temp = "31.0")
        val end = RunLedger.boundaryLine(
            2_000L, "run-1", RunLedger.BOUNDARY_END, "event", "step-1", "stopped", temp = "38.5"
        )
        val health = LedgerShare.captureHealth(listOf(begin, end, "t=3 fps=8 cost=40 age=12 screen=1080x2340"))
        // The numbers go through the report's own formatter, so the assertion is on the shape and on
        // each reading landing on its own side of the arrow.
        assertTrue(health, health.contains("temp begin 31"))
        assertTrue(health, health.contains("→ end 38.5"))
    }

    @Test
    fun aDayWithNoReadingIsADashAndNotAZero() {
        val health = LedgerShare.captureHealth(listOf("t=3 fps=8 cost=40 age=12 screen=1080x2340"))
        assertTrue(health, health.contains("temp —"))
        assertEquals(false, health.contains("temp 0"))
    }
}
