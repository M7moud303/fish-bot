package com.fishbot

import com.fishbot.record.AppLog
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A rotation says so in the file it starts.
 *
 * rotate() deletes the older file and renames the current one, and nothing recorded the cut - so the file he
 * sends held only the lines written since, and its header counted those as the day's. The marker goes into the
 * mechanism lens, which is the section the day split reads, and the header counts the markers it can see.
 */
class LogRolloverTest {

    @Test
    fun aDayWithNoRotationCountsZero() {
        assertEquals(0, AppLog.rolloverCount(listOf("12:00:01 safety started", "12:00:02 mechanism sweep")))
    }

    @Test
    fun everyRotationTheFileStillShowsIsCounted() {
        val lines = listOf(
            "23:10:00 mechanism " + AppLog.ROLLOVER + " — the lines before this one are in the previous file",
            "23:10:01 safety started",
            "23:20:00 mechanism " + AppLog.ROLLOVER + " — the lines before this one are in the previous file"
        )
        assertEquals(2, AppLog.rolloverCount(lines))
    }

    @Test
    fun theMarkerNamesItselfAndNotALineThatMentionsLogs() {
        assertEquals("log rolled over", AppLog.ROLLOVER)
        assertEquals(0, AppLog.rolloverCount(listOf("a line about the log rolled over by hand")))
    }
}
