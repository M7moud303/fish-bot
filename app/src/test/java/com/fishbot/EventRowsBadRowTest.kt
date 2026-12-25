package com.fishbot

import android.content.Context
import com.fishbot.store.EventRows
import com.fishbot.store.GlobalEvents
import com.fishbot.store.SharedStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * One row that will not read is one row.
 *
 * A row file that cannot be read used to take the whole list with it: the parse was caught, but
 * everything built from it was not, so a half-written row threw out of `list()` and the caller saw a
 * failure instead of the rows he taught. These tests put a broken row beside good ones and check
 * that the good ones still come back, that the broken one is named in the log, and that it says so
 * once rather than every time the list is read.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventRowsBadRowTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun good(id: String, name: String): String =
        """{"id":"$id","name":"$name","path":[{"id":"s1","image":"a.png","action":"tap","x":1,"y":2}],"play":[]}"""

    private fun write(dir: File, name: String, body: String) {
        dir.mkdirs()
        File(dir, "$name.json").writeText(body)
    }

    private fun safetyLog(): String {
        val f = File(context.filesDir, "safety.log")
        return if (f.isFile) f.readText() else ""
    }

    @Test
    fun aBrokenRowDoesNotTakeTheOnesHeTaughtWithIt() {
        val dir = SharedStore.windowDir(context)
        write(dir, "r1", good("r1", "First"))
        write(dir, "r2", "{ this is not a row")
        write(dir, "r3", good("r3", "Third"))

        val ids = EventRows.list(context, "acct").map { it.id }

        assertTrue("the row before the broken one is gone", ids.contains("r1"))
        assertTrue("the row after the broken one is gone", ids.contains("r3"))
        assertFalse("the broken row came back as a row", ids.contains("r2"))
    }

    @Test
    fun theBrokenRowIsNamedInTheLog() {
        val dir = SharedStore.windowDir(context)
        write(dir, "r1", good("r1", "First"))
        write(dir, "broken", "{ this is not a row")

        EventRows.list(context, "acct")

        val log = safetyLog()
        assertTrue("the broken row was skipped without a word: $log", log.contains("broken.json"))
    }

    @Test
    fun theBrokenRowSaysSoOnceAndNotOnEveryRead() {
        val dir = SharedStore.windowDir(context)
        write(dir, "broken", "{ this is not a row")

        EventRows.list(context, "acct")
        EventRows.list(context, "acct")
        EventRows.list(context, "acct")

        val mentions = safetyLog().split("broken.json").size - 1
        assertEquals("a row that stays broken wrote $mentions lines", 1, mentions)
    }

    @Test
    fun aRowThatFaultsWhileBeingBuiltIsSkippedAndTheRestLoad() {
        val dir = SharedStore.windowDir(context)
        write(dir, "r1", good("r1", "First"))
        write(dir, "r2", good("r2", "Second"))
        write(dir, "r3", good("r3", "Third"))
        // The real fault here is a picture that will not decode inside a step, which arrives as an
        // Error and not as an Exception: that is why the catch is not narrowed to Exception.
        EventRows.rowBuildHook = { file ->
            if (file.nameWithoutExtension == "r2") throw OutOfMemoryError("the picture would not decode")
        }
        try {
            val ids = EventRows.list(context, "acct").map { it.id }
            assertTrue("the row before the faulty one is gone", ids.contains("r1"))
            assertTrue("the row after the faulty one is gone", ids.contains("r3"))
            assertFalse("the row that faulted came back as a row", ids.contains("r2"))
            assertTrue("the faulty row was skipped without a word", safetyLog().contains("r2.json"))
        } finally {
            EventRows.rowBuildHook = null
        }
    }

    @Test
    fun aBrokenCatalogueEntryDoesNotEmptyTheCatalogue() {
        val dir = GlobalEvents.dir(context)
        write(dir, "e1", """{"name":"Harvest"}""")
        write(dir, "e2", "{ not an event")

        val rows = EventRows.list(context, "acct")

        assertTrue(
            "the catalogue lost every entry because one would not read",
            rows.any { it.name == "Harvest" }
        )
    }
}
