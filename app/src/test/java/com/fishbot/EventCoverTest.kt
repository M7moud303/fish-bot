package com.fishbot

import android.graphics.Bitmap
import com.fishbot.record.EventCover
import com.fishbot.store.AccountStore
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
 * The cover is one file per event, replaced rather than accumulated, and the file's existence is
 * the answer.
 *
 * What this proves: the write lands in the account's own covers folder, a second run replaces the
 * first instead of adding a file, an id that is not a file name still maps to one flat file, a
 * blank id writes nothing, and pruning drops only the events that are gone.
 *
 * What it does not prove, because only the phone can: that the picture is 240 pixels wide and what
 * it weighs on disk. Robolectric does not encode real pixels, so the size is a number to read off
 * the first real run.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventCoverTest {

    private val context get() = RuntimeEnvironment.getApplication()

    private fun frame(w: Int = 1080, h: Int = 2400): Bitmap =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

    private fun coversDir(): File =
        File(AccountStore.dir(context), "covers")

    @Test
    fun aCoverLandsInTheAccountsOwnFolder() {
        assertTrue(EventCover.save(context, "row-1", frame()))
        assertTrue(EventCover.has(context, "row-1"))
        val file = File(coversDir(), "row-1.png")
        assertTrue("one file, named after the row", file.isFile)
        assertTrue("and it has bytes in it", file.length() > 0L)
    }

    @Test
    fun theNextRunReplacesTheCoverInsteadOfAddingOne() {
        EventCover.save(context, "row-1", frame())
        EventCover.save(context, "row-1", frame())
        assertEquals("one file per event, however many runs", 1, coversDir().listFiles()?.size)
    }

    @Test
    fun anIdThatIsNotAFileNameStillMakesOneFlatFile() {
        assertTrue(EventCover.save(context, "rowpath:a/b", frame()))
        assertTrue(EventCover.has(context, "rowpath:a/b"))
        assertEquals("nothing was created in a subfolder", 1, coversDir().listFiles()?.size)
    }

    @Test
    fun aBlankIdWritesNothing() {
        assertFalse(EventCover.save(context, "   ", frame()))
        assertEquals(0, coversDir().listFiles()?.size ?: 0)
    }

    @Test
    fun pruneKeepsOnlyTheEventsThatAreStillThere() {
        EventCover.save(context, "kept", frame())
        EventCover.save(context, "gone", frame())
        EventCover.prune(context, setOf("kept"))
        assertTrue(EventCover.has(context, "kept"))
        assertFalse("a deleted event does not leave its picture behind", EventCover.has(context, "gone"))
    }

    @Test
    fun anEmptyRowSetPrunesNothing() {
        EventCover.save(context, "row-1", frame())
        // A read that failed looks like a list with no rows. Pruning on that would delete every
        // cover he has, so a prune with nothing to keep keeps everything.
        EventCover.prune(context, emptySet())
        assertTrue(EventCover.has(context, "row-1"))
    }

    @Test
    fun anEventWithNoCoverHasNone() {
        assertFalse(EventCover.has(context, "never-run"))
    }
}
