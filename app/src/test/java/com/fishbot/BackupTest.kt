package com.fishbot

import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.Backup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules a backup and a restore stand on, run without a zip.
 *
 * None of this was covered: the restore writes over what is on his phone, and the two decisions that
 * matter - what goes into a backup, and where an entry of one may be written - had no test at all.
 */
class BackupTest {

    @Test
    fun theCountsNameBothFoldersARowAndItsPicturesLiveIn() {
        val (rows, images) = Backup.counts(
            listOf(
                "window/a.json",
                "accounts/acc1/window/b.json",
                "images/p1.png",
                "accounts/acc1/images/p2.png",
                "shared_prefs/fishbot.xml"
            )
        )
        assertEquals("rows", 2, rows)
        assertEquals("pictures", 2, images)
    }

    @Test
    fun theGalleryTheLogsAndAWreckedRestoreStayOut() {
        assertTrue("the capture gallery is not his work", Backup.shouldSkip("frames/1.png"))
        assertTrue("a running log is not a record", Backup.shouldSkip("log.txt"))
        assertTrue("the ledger is a running log too", Backup.shouldSkip("runledger/day.txt"))
        assertTrue("a restore that died leaves a wreck", Backup.shouldSkip("window/a.json.restore"))
        assertFalse("a taught row goes in", Backup.shouldSkip("window/a.json"))
        assertFalse("a row's pictures go in", Backup.shouldSkip("accounts/acc1/images/p2.png"))
        assertFalse("the shared step library goes in", Backup.shouldSkip("steps.json"))
        assertFalse("its pictures go in", Backup.shouldSkip("steps/pic.png"))
    }

    @Test
    fun aFormatThisBuildDoesNotKnowIsNotRead() {
        assertNull(
            "a newer backup is not a file this build can half-read",
            Backup.parseManifest("""{"format":${Backup.FORMAT + 1},"files":3}""")
        )
        assertNull("a file with no format is not ours", Backup.parseManifest("""{"files":3}"""))
        val known = Backup.parseManifest("""{"format":${Backup.FORMAT},"files":3,"bytes":9}""")
        assertEquals("files", 3, known?.files)
        assertEquals("bytes", 9L, known?.bytes)
    }

    @Test
    fun anEntryThatEscapesIsNotWritten() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertNull("an absolute path is not ours", Backup.targetFor(context, "/data/data/com.fishbot/x"))
        assertNull("a name that climbs out is not ours", Backup.targetFor(context, "files/../evil"))
        assertNull("a prefs entry has no folder in it", Backup.targetFor(context, "prefs/a/b.xml"))
        assertNull("an entry outside the two roots is not ours", Backup.targetFor(context, "other/x.json"))
        val row = Backup.targetFor(context, "files/window/a.json")
        assertEquals(
            "a row lands under the app's own files",
            java.io.File(context.filesDir, "window/a.json").absolutePath,
            row?.absolutePath
        )
    }
}
