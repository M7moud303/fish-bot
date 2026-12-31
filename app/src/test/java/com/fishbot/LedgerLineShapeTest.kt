package com.fishbot

import com.fishbot.record.RunLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every line the ledger writes opens with the two fields the report reads.
 *
 * LedgerShare decides which day a line belongs to from `t=` and which account it belongs to from
 * `acct=`. Four writers left both off - the press age, the pause, the resume and the space line - so
 * those lines were counted as older than today and landed in a nameless bucket in the per-account
 * section, and the press-age lines alone outnumber the real ones because one is written per press.
 *
 * The four builders are pure, so their shape is checked here without a file or a phone.
 */
class LedgerLineShapeTest {

    private val at = 1_800_000_000_000L

    private fun opensWithTime(line: String) =
        assertEquals("the line opens with its own time", "t=$at", line.substringBefore(' '))

    @Test
    fun thePressElsewhereLineCarriesTheBoxNumbersToo() {
        // `share=` is the whole screen, so it cannot tell two cells of forty from ten of four hundred. The three
        // numbers beside it are the control's own face and the floor the judgement used.
        val line = RunLedger.pressElsewhereLine(
            at = at, event = "rowpath:event-1", step = "s1", box = "10,20,30x40",
            share = 0.42f, popup = "no", gone = 0, changed = 2, cells = 40, floor = 2
        )
        assertTrue(line, line.contains("changed=2"))
        assertTrue(line, line.contains("cells=40"))
        assertTrue(line, line.contains("floor=2"))
        // And a caller that does not have them writes the line it wrote before.
        val old = RunLedger.pressElsewhereLine(at, "rowpath:event-1", "s1", "1,2,3x4", 0.5f, "unknown")
        assertTrue("the old shape lost nothing: " + old, old.endsWith("gone=0"))
    }

    @Test
    fun bothPressLinesCarryTheAccountSoTheReportFilesThemWithTheirRun() {
        // Without acct= the report groups them into «بدون حساب», apart from their own run=begin and run=end - and the
        // run whose presses all read as nothing is exactly the run those lines exist to explain.
        val elsewhere = RunLedger.pressElsewhereLine(
            at = at, event = "rowpath:e", step = "s1", box = "1,2,3x4", share = 0.5f, popup = "no", acct = "acc1"
        )
        opensWithTime(elsewhere)
        assertTrue(elsewhere, elsewhere.contains("acct=acc1"))
        val nothing = RunLedger.pressNothingLine(
            at = at, event = "rowpath:e", step = "s1", box = "1,2,3x4", share = 0.01f, dead = 2, acct = "acc1"
        )
        opensWithTime(nothing)
        assertTrue(nothing, nothing.contains("acct=acc1"))
    }

    @Test
    fun thePressAgeLineCarriesTheTimeAndTheAccount() {
        val line = RunLedger.pressAgeLine(at, "step-0", 240L, "acc1")
        opensWithTime(line)
        assertTrue("the account is named", line.contains("acct=acc1"))
        assertTrue("and what it was written for survives", line.contains("frameAge=240") && line.contains("step=step-0"))
    }

    @Test
    fun thePauseLineCarriesTheTimeAndTheAccount() {
        val line = RunLedger.pauseLine(at, "com.other.app", "step-0", "acc1")
        opensWithTime(line)
        assertTrue("the account is named", line.contains("acct=acc1"))
        assertTrue("and the app that took the screen", line.contains("app=com.other.app"))
    }

    @Test
    fun theResumeLineCarriesTheTimeAndTheAccount() {
        val line = RunLedger.resumeLine(at, 4_000L, "step-0", "acc1")
        opensWithTime(line)
        assertTrue("the account is named", line.contains("acct=acc1"))
        assertTrue("and how long it was away", line.contains("after=4000"))
    }

    @Test
    fun theSpaceLineCarriesTheTimeAndTheAccount() {
        val line = RunLedger.spaceLine(at, 40L, 5L * 1024L * 1024L, "acc1")
        opensWithTime(line)
        assertTrue("the account is named", line.contains("acct=acc1"))
        assertTrue("and the megabytes it freed", line.contains("mb=5"))
    }

    @Test
    fun aLineWithNoAccountReadsAsAnEmptyOneRatherThanMissing() {
        // The label cannot always be read; the field is written empty rather than left out, so a reader
        // never has to tell "no account" from "an older line".
        val line = RunLedger.pauseLine(at, "app", "step")
        opensWithTime(line)
        assertTrue(line.contains("acct="))
    }
}
