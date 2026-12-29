package com.fishbot

import com.fishbot.record.LedgerShare
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The report's ceiling, cut on line boundaries.
 *
 * The two cuts used to land on a character count: the header could end mid-line - through the
 * capture/cost/age line itself - and the first line after the marker was the tail of an attempt line
 * with no `t=`, while the header's counts had been computed from whole lines. The trim is pure, so
 * both edges are checked here without a phone; the full report needs a context and is Robolectric.
 */
class LedgerTrimTest {

    private val cap = 2_000
    private val headerKeep = 200

    /** Lines that look like the ledger's own, so "starts with t=" means what it says. */
    private fun body(lines: Int, lineLength: Int = 40): String =
        (0 until lines).joinToString("\n") { i ->
            "t=$i " + "x".repeat((lineLength - 12).coerceAtLeast(1))
        } + "\n"

    @Test
    fun aShortBodyIsUntouched() {
        val short = body(3)
        assertEquals(short, LedgerShare.trimmed(short, cap, headerKeep))
    }

    @Test
    fun theHeaderEndsOnALineBoundary() {
        val text = body(400)
        val out = LedgerShare.trimmed(text, cap, headerKeep)
        val markerAt = out.indexOf("\n… ")
        val header = out.substring(0, markerAt)
        // Everything the trim kept of the header is whole lines: the last one ends where it was written.
        assertTrue("the header ends on a line end", header.endsWith("\n"))
        assertTrue("and the marker opens its own line", out.contains("\n… "))
    }

    @Test
    fun theTailStartsAtTheBeginningOfALine() {
        val text = body(400)
        val out = LedgerShare.trimmed(text, cap, headerKeep)
        val tail = out.substringAfter(" characters trimmed …\n")
        assertTrue("the first line of the tail is a whole record", tail.startsWith("t="))
    }

    @Test
    fun theResultStaysInsideTheCeiling() {
        val text = body(400)
        assertTrue(LedgerShare.trimmed(text, cap, headerKeep).length <= cap)
    }

    @Test
    fun aBodyWithNoLineEndStillComesBack() {
        // One huge line: there is no boundary to cut at, so the trim must not throw or lose the text.
        val oneLine = "x".repeat(5_000)
        val out = LedgerShare.trimmed(oneLine, cap, headerKeep)
        assertTrue(out.length <= cap)
        assertTrue(out.contains("characters trimmed"))
    }

    @Test
    fun aHeaderLongerThanItsOwnFirstLineIsKeptWhole() {
        // The first line alone is longer than the header budget: the cut cannot be inside it, so the
        // header keeps nothing rather than half a line, and the tail still starts at a line.
        val text = "t=0 " + "y".repeat(300) + "\n" + body(400)
        val out = LedgerShare.trimmed(text, cap, headerKeep)
        val tail = out.substringAfter(" characters trimmed …\n")
        assertTrue(tail.startsWith("t="))
    }
}
