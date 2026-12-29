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
    fun aRowCopiedIntoTheSharedFolderIsCountedOnce() {
        // The migration copies an account's rows into filesDir/window and its pictures into
        // filesDir/images under the same names, and keeps both. The same work in two folders is one
        // row and one picture - counting paths said two of each on every phone that had migrated.
        val (rows, images) = Backup.counts(
            listOf(
                "window/a.json",
                "accounts/acc1/window/a.json",
                "images/p1.png",
                "accounts/acc1/images/p1.png",
                "shared_prefs/fishbot.xml"
            )
        )
        assertEquals("one row, in both folders", 1, rows)
        assertEquals("one picture, in both folders", 1, images)
    }

    @Test
    fun aRowThatOnlyLivesInItsAccountFolderIsStillCounted() {
        // A phone where the migration has not run yet: the work is only in the account's own folders,
        // and a backup of it still has to say how much of it there is.
        val (rows, images) = Backup.counts(
            listOf("accounts/acc1/window/b.json", "accounts/acc1/images/p2.png")
        )
        assertEquals("rows", 1, rows)
        assertEquals("pictures", 1, images)
    }

    @Test
    fun theGalleryTheLogsAndAWreckedRestoreStayOut() {
        assertTrue("the capture gallery is not his work", Backup.shouldSkip("frames/1.png"))
        assertTrue("a running log is not a record", Backup.shouldSkip("log.txt"))
        assertTrue("the ledger is a running log too", Backup.shouldSkip("runledger/day.txt"))
        assertTrue("a restore that died leaves a wreck", Backup.shouldSkip("window/a.json.restore"))
        assertTrue("the safety log is a running log too", Backup.shouldSkip("safety.log"))
        assertTrue("and its previous file", Backup.shouldSkip("app.log.1"))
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

    @Test
    fun anOlderBackupsLogsAreNotWrittenBack() {
        // The backups already in his Downloads were written before the log rule existed, so they carry
        // log.txt and safety.log. A restore wrote them over the new install's log, and the first thing
        // he read on the diagnostics page was a fault from before the reinstall, with nothing saying
        // which install wrote it. What a backup leaves out, a restore leaves out.
        for (stale in listOf(
            "files/log.txt", "files/log.txt.1", "files/boot.txt", "files/last-crash.txt",
            "files/launch-crash.txt", "files/safety.log", "files/safety.log.1",
            "files/app.log", "files/app.log.1", "files/frames/day/0001.webp", "files/runledger/run.txt"
        )) {
            assertTrue("$stale is a log or a capture, not his work", Backup.isStaleEntry(stale))
        }
        for (his in listOf(
            "files/window/row1.json", "files/window/row1.webp", "files/images/p1.webp",
            "files/config.json", "files/accounts/a1/window/row1.json", "files/undo/row1-path-0.json",
            "files/teach-draft.json", "prefs/fishbot.xml", "manifest.json"
        )) {
            assertFalse("$his is his work and comes back", Backup.isStaleEntry(his))
        }
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertNull("an old backup's log entry lands nowhere", Backup.targetFor(context, "files/log.txt"))
        assertNull("and neither does its gallery", Backup.targetFor(context, "files/frames/day/0001.webp"))
        val row = Backup.targetFor(context, "files/window/row1.json")
        assertEquals(
            "a row still lands under the app's own files",
            java.io.File(context.filesDir, "window/row1.json").absolutePath,
            row?.absolutePath
        )
    }
}
