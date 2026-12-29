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
