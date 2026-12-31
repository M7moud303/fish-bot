package com.fishbot

import com.fishbot.store.Backup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a restore does to the settings that are in the running process.
 *
 * The restored file is the state at the moment of the backup, so a key it never carried cannot outlive it. Adding
 * and replacing alone left the newer key in the live map, commit wrote the whole map back, and the next settings
 * write put it over the file the restore had just written - while the page said the restore worked.
 */
class BackupPrefsTest {

    @Test
    fun aRestoreDropsTheKeysTheBackupNeverCarried() {
        val live = setOf("bubble_on", "bubble_on.chosen")
        val inFile = setOf("bubble_on")
        assertEquals(listOf("bubble_on.chosen"), Backup.keysToDrop(live, inFile))
    }

    @Test
    fun aFileWithMoreKeysThanTheLiveMapDropsNothing() {
        val live = setOf("bubble_on")
        val inFile = setOf("bubble_on", "bubble_on.chosen", "day_start_hour")
        assertTrue(Backup.keysToDrop(live, inFile).isEmpty())
    }

    @Test
    fun theSameValueUnderADifferentKeyIsStillDropped() {
        // Compared by key, never by value: this is the pair the bubble's own defaults turn on.
        assertEquals(listOf("b"), Backup.keysToDrop(setOf("a", "b"), setOf("a")))
    }
}
