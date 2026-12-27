package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.capture.FrameDeleteResult
import com.fishbot.capture.FrameStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The frames live in the app's own folder, and the folder keeps itself bounded.
 *
 * They used to be written into the phone's gallery through MediaStore: every frame of every run sat
 * among his own photos, and clearing them needed a system confirmation sheet. Now they are files the
 * app owns, what was already in the gallery is copied over once, and the folder drops its oldest day
 * rather than growing for ever.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FrameStoreTest {

    private lateinit var context: Context

    private companion object {
        /** One clock for the whole class: a throttle that saw a later time must still let a test in. */
        var shared = 1_700_000_000_000L
    }

    /** The cap is throttled across saves, so every ask in the run is later than the one before it. */
    private fun tick(): Long {
        shared += 120_000
        return shared
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        FrameStore.root(context).deleteRecursively()
    }

    private fun frame(day: String, name: String, bytes: Int = 16, modified: Long = 0L): File {
        val dir = FrameStore.dayDir(context, day)
        dir.mkdirs()
        val file = File(dir, name)
        file.writeBytes(ByteArray(bytes))
        if (modified > 0) file.setLastModified(modified)
        return file
    }

    @Test
    fun aDayIsAFolderAndTheNewestFrameComesFirst() {
        frame("2026-12-25", "10-00-00-000.jpg", modified = 1_000)
        frame("2026-12-26", "11-00-00-000.jpg", modified = 3_000)
        frame("2026-12-26", "12-00-00-000.jpg", modified = 4_000)

        val listed = FrameStore.list(context, Int.MAX_VALUE)

        assertEquals("every frame, not one a day", 3, listed.size)
        assertEquals("the newest frame is the first row", "12-00-00-000.jpg", listed[0].name)
        assertEquals(3, FrameStore.count(context))
        // A file the app owns, not a MediaStore entry: that is what makes deleting it a plain delete.
        assertEquals("file", listed[0].uri.scheme)
        assertTrue(File(listed[0].uri.path!!).exists())
    }

    @Test
    fun deleteRemovesTheFilesAndCountsThem() {
        val one = frame("2026-12-26", "a.jpg")
        val two = frame("2026-12-26", "b.jpg")
        val listed = FrameStore.list(context, Int.MAX_VALUE)

        val result = FrameStore.delete(context, listed) as FrameDeleteResult.Completed

        assertEquals(2, result.deleted)
        assertEquals(0, result.failed)
        assertFalse(one.exists())
        assertFalse(two.exists())
        assertEquals(0, FrameStore.count(context))
    }

    @Test
    fun theCapDropsTheOldestDayWholeAndKeepsToday() {
        val today = "2026-12-27"
        frame("2026-12-24", "old1.jpg")
        frame("2026-12-24", "old2.jpg")
        frame("2026-12-24", "old3.jpg")
        frame("2026-12-26", "mid.jpg")
        frame(today, "now.jpg")
        repeat(FrameStore.CAP_FRAMES - 4) { frame("2026-12-25", "bulk-$it.jpg") }
        assertEquals("one frame over the cap", FrameStore.CAP_FRAMES + 1, FrameStore.count(context))

        val dropped = FrameStore.enforceCap(context, tick())

        assertEquals("the oldest day, all three of it", 3, dropped)
        assertFalse("the oldest day is gone", File(FrameStore.dayDir(context, "2026-12-24"), "old1.jpg").exists())
        assertTrue("the next day stays", File(FrameStore.dayDir(context, "2026-12-26"), "mid.jpg").exists())
        assertTrue("today is never touched", File(FrameStore.dayDir(context, today), "now.jpg").exists())
        assertTrue(FrameStore.count(context) <= FrameStore.CAP_FRAMES)
    }

    @Test
    fun aFolderUnderTheCapIsLeftAlone() {
        frame("2026-12-26", "a.jpg")
        frame("2026-12-27", "b.jpg")

        val dropped = FrameStore.enforceCap(context, tick())

        assertEquals("nothing to drop", 0, dropped)
        assertEquals(2, FrameStore.count(context))
    }

    @Test
    @Config(sdk = [28])
    fun theOldGalleryIsCopiedOnceAndTheOriginalsStay() {
        val old = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES), FrameStore.FOLDER)
        val oldDay = File(old, "2026-12-01").apply { mkdirs() }
        val original = File(oldDay, "09-00-00-000.jpg").apply { writeBytes(ByteArray(8)) }

        assertTrue(FrameStore.migrationNeeded(context))
        val copied = FrameStore.migrateOldGallery(context)

        assertEquals("one frame came over", 1, copied)
        assertTrue("it is here now", File(FrameStore.dayDir(context, "2026-12-01"), original.name).exists())
        assertTrue("and it is still his, where it was", original.exists())
        assertFalse("the copy is a one-time job", FrameStore.migrationNeeded(context))
        assertEquals("a second open copies nothing", 0, FrameStore.migrateOldGallery(context))
    }
}
