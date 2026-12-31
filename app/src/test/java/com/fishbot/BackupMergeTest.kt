package com.fishbot

import com.fishbot.store.Backup
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An import adds and replaces, it never removes - and it replaces only when the copy in the file is newer.
 *
 * A backup is as old as the day it was made. Restoring last week's file onto a phone taught since then put the older
 * rows over the newer ones: the loss the backup exists to prevent, done by the restore's own hand. The rule is one
 * comparison, and it is pure so both sides of it can be pinned here.
 */
class BackupMergeTest {

    private fun row(updatedAt: Long) = """{"id":"e1","name":"صف","updatedAt":$updatedAt}"""

    @Test
    fun aNewerCopyInTheBackupWins() {
        assertTrue(Backup.incomingWins(row(2000), row(1000)))
    }

    @Test
    fun anOlderCopyInTheBackupDoesNot() {
        assertFalse("a restore put last week's row over a newer one", Backup.incomingWins(row(1000), row(2000)))
    }

    @Test
    fun theSameMomentIsNotNewer() {
        assertFalse(Backup.incomingWins(row(1000), row(1000)))
    }

    @Test
    fun aFileThatDoesNotSayWhenItWasWrittenNeverReplacesOneThatIsThere() {
        assertFalse(Backup.incomingWins("""{"id":"e1"}""", row(1000)))
        assertFalse(Backup.incomingWins(row(2000), """{"id":"e1"}"""))
        assertFalse(Backup.incomingWins("not a document at all", row(1000)))
        assertFalse(Backup.incomingWins(null, row(1000)))
    }

    @Test
    fun theStampIsReadFromTheKeysTheFilesActuallyCarry() {
        // A row carries updatedAt, a library entry taughtAt, a mode its own savedAt.
        assertTrue(Backup.stampOf("""{"updatedAt":7000}""") == 7000L)
        assertTrue(Backup.stampOf("""{"taughtAt":8000}""") == 8000L)
        assertTrue(Backup.stampOf("""{"savedAt":9000}""") == 9000L)
        assertTrue(Backup.stampOf("""{"id":"e1"}""") == null)
    }
}
