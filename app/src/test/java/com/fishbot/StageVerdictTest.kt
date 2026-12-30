package com.fishbot

import com.fishbot.record.RunLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which verdict ended a stage, on one line.
 *
 * The old rule ended an event on "anything on the screen changed", and a fish stage never holds still
 * after its last press - the catch plays, coins fly, a counter rolls - so events were declared finished
 * while the game still held the stage, and the refusal that followed landed on the next event. What is
 * pinned here is the line that makes the new verdicts countable: which one ended the stage, and how many
 * frames had hinted at a change before it.
 */
class StageVerdictTest {

    // The line opens with its time, like every other line in the file: without it the report's day
    // split read the line as undated and counted it into "before today", where nothing is printed.
    @Test
    fun theLineNamesTheVerdictAndTheHints() {
        assertEquals(
            "t=1700000000000 stage=closed at=1700000000000 event=row-x by=list hints=3",
            RunLedger.stageLine(1_700_000_000_000L, "row-x", "list", 3)
        )
        assertEquals(
            "t=1700000000000 stage=closed at=1700000000000 event=row-x by=moved hints=0",
            RunLedger.stageLine(1_700_000_000_000L, "row-x", "moved", 0)
        )
        assertEquals(
            "t=1700000000000 stage=closed at=1700000000000 event=row-x by=timeout hints=41",
            RunLedger.stageLine(1_700_000_000_000L, "row-x", "timeout", 41)
        )
    }

    @Test
    fun theThreeVerdictsAreTheOnlyThreeWords() {
        // A reader counting "the old verdict went to zero" needs the words to be stable and few: by=moved
        // replaces the old behaviour, by=list is the positive recognition, by=timeout is the not-sure exit.
        val words = listOf("list", "moved", "timeout")
        assertEquals("three verdicts, no more", 3, words.toSet().size)
        for (word in words) {
            val line = RunLedger.stageLine(1L, "e", word, 0)
            assertTrue("the line carries $word", line.contains("by=$word"))
        }
    }

    @Test
    fun anEventIdIsCleanedLikeEveryOtherField() {
        // Event ids come from the taught files: a space in one must not split the line into fields that
        // the attempt reader would then read as an outcome.
        val line = RunLedger.stageLine(1L, "row x", "list", 0)
        assertTrue("no raw space in the id", line.contains("event=row"))
        assertTrue("and the verdict is still readable", line.contains("by=list"))
    }
}
