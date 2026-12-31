package com.fishbot

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every key the report reads out of a ledger line is a key the ledger writes.
 *
 * The ledger is a file of `key=value` lines written by one half of the app and read by the other, and the
 * night's repeated defect lived exactly on that seam: `refusals=` written on every end seam and printed by
 * nothing, `temp=` collected by a reader that never asked which seam it came from, and a step reader rebuilt by
 * hand three times. `StepKeySetsTest` holds the step's two halves apart; this is the same guard for the
 * report's half of the ledger.
 *
 * Both sides are read out of the source, so it needs no Android and no phone. It is a textual scan, not a
 * compiler: a key assembled from a variable, or written by a builder outside `RunLedger`, is invisible to it.
 * The declared list below is that second case, and the floor is what stops a scan that stopped matching from
 * reporting a clean tree.
 */
class LedgerKeySetsTest {

    private val main = File("src/main/java")

    /** The keys `LedgerShare` takes out of a line: every `field(<expr>, "key=")` in its own source. */
    private fun readKeys(): Set<String> =
        Regex("field\\([^,]+,\\s*\"([A-Za-z_]+)=\"\\)")
            .findAll(File(main, "com/fishbot/record/LedgerShare.kt").readText())
            .map { it.groupValues[1] }
            .toSet()

    /**
     * The keys `RunLedger` writes, from the string literals it builds its lines with.
     *
     * Every line the report reads is built in that one file - the attempts, the seams, the stage lines, the
     * press age - so a key the report reads that is not in here is either a reader for a field nobody writes,
     * or a writer that moved out of `RunLedger` and should be named below.
     */
    private fun writtenKeys(): Set<String> {
        val literal = Regex("\"([^\"\\n]*)\"")
        val assigned = Regex("(?<![A-Za-z0-9_])([a-z][A-Za-z0-9_]*)=")
        val out = HashSet<String>()
        literal.findAll(File(main, "com/fishbot/record/RunLedger.kt").readText()).forEach { m ->
            assigned.findAll(m.groupValues[1]).forEach { out.add(it.groupValues[1]) }
        }
        return out
    }

    @Test
    fun everyKeyTheReportReadsIsAKeyTheLedgerWrites() {
        val read = readKeys()
        val written = writtenKeys()
        // The scan has to have found both sides, or a regex that stopped matching would pass this file.
        assertTrue("the scan found no keys in LedgerShare: " + read.size, read.size >= 20)
        assertTrue("the scan found no keys in RunLedger: " + written.size, written.size >= 30)
        // Written outside RunLedger, and read here on purpose: `pass` is put on a seam by boundaryLine's own
        // `" pass=" +` line, and `dropped` is the trim marker's count, which RunLedger.trim writes.
        val elsewhere = setOf("pass", "dropped")
        val orphans = read.filter { it !in written && it !in elsewhere }.sorted()
        assertTrue(
            "the report reads keys the ledger never writes: " + orphans +
                " - a reader for a field no line carries prints a dash for ever",
            orphans.isEmpty()
        )
    }
}
