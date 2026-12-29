package com.fishbot

import com.fishbot.record.AutoRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A draft reaches the disk in one piece.
 *
 * The teach checkpoint writes every two seconds for the length of a teach. Written in place, a kill
 * inside that truncate-and-write leaves half a JSON document, recoverDraft parses it in a try and
 * recovers nothing - the mechanism built to survive a kill losing the teach. This checks the two
 * properties the helper can hold without a phone: the draft is replaced whole, and a failed write
 * leaves the draft that was already there untouched.
 *
 * The kill itself is his phone's test, not this one's.
 */
class DraftWriteTest {

    private fun tempDir(): File = File.createTempFile("draft", "dir").let {
        it.delete()
        it.mkdirs()
        it.deleteOnExit()
        it
    }

    @Test
    fun theDraftIsReplacedWholeAndNoSiblingIsLeftBehind() {
        val dir = tempDir()
        val file = File(dir, "teach-draft.json")
        AutoRecord.writeDraftFile(file, "{\"n\":1}")
        assertEquals("{\"n\":1}", file.readText())
        AutoRecord.writeDraftFile(file, "{\"n\":2}")
        assertEquals("{\"n\":2}", file.readText())
        assertFalse("the sibling is gone", File(dir, "teach-draft.json.tmp").exists())
        assertEquals("and nothing else was written beside it", 1, dir.listFiles()!!.size)
    }

    @Test
    fun aWriteThatCannotBeStagedLeavesTheOldDraftAlone() {
        // The sibling path is taken by a directory, so the staged write cannot happen. The draft on
        // disk is still the last complete one rather than half of the new one.
        val dir = tempDir()
        val file = File(dir, "teach-draft.json")
        AutoRecord.writeDraftFile(file, "{\"n\":1}")
        assertTrue(File(dir, "teach-draft.json.tmp").mkdirs())
        var threw = false
        try {
            AutoRecord.writeDraftFile(file, "{\"n\":2}")
        } catch (e: Throwable) {
            threw = true
        }
        assertTrue("the write failed loudly rather than silently", threw)
        assertEquals("the previous draft is intact", "{\"n\":1}", file.readText())
    }
}
