package com.fishbot

import com.fishbot.capture.CaptureService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What survives when the log outgrows its cap.
 *
 * `log.txt` used to be deleted whole the moment it passed 200 KB, which threw away exactly the lines
 * written just before a crash - the only ones anyone wants. The newest lines are kept now, and these
 * tests pin that: the last line is still there, the oldest is gone, the result fits the cap in bytes,
 * and it starts at a line boundary rather than in the middle of one.
 */
class LogTailTest {

    private fun lines(count: Int, word: String = "line"): String =
        (0 until count).joinToString("\n") { "$word $it" } + "\n"

    @Test
    fun aLogUnderTheCapIsLeftExactlyAsItIs() {
        val text = lines(50)
        assertEquals(text, CaptureService.keptLogTail(text, 10_000))
    }

    @Test
    fun aLogOverTheCapKeepsItsNewestLines() {
        val text = lines(20_000)
        assertTrue("the fixture is not over the cap", text.toByteArray().size > 100_000)

        val kept = CaptureService.keptLogTail(text, 100_000)

        assertTrue("the kept log is still over the cap", kept.toByteArray().size <= 100_000)
        assertTrue("the newest line was thrown away", kept.contains("line 19999"))
        assertFalse("the oldest line survived the trim", kept.startsWith("line 0"))
        assertTrue(
            "the kept text starts in the middle of a line: ${kept.take(20)}",
            kept.startsWith("line ")
        )
    }

    @Test
    fun theCapIsMeasuredInBytesSoArabicIsNotCountedShort() {
        val text = (0 until 40_000).joinToString("\n") { "سطر $it" } + "\n"
        assertTrue("the fixture is not over the cap in bytes", text.toByteArray().size > 200_000)

        val kept = CaptureService.keptLogTail(text, 200_000)

        assertTrue("the kept log is over the cap in bytes", kept.toByteArray().size <= 200_000)
        assertTrue("the newest line was thrown away", kept.contains("سطر 39999"))
    }

    @Test
    fun oneLineLongerThanTheCapIsStillKeptWhole() {
        val huge = "x".repeat(500)
        val kept = CaptureService.keptLogTail(huge, 100)
        assertEquals("a single line that cannot fit is kept rather than emptied", huge, kept)
    }
}
