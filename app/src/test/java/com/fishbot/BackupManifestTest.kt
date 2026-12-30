package com.fishbot

import com.fishbot.store.Backup
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * What a backup writes into its manifest is what a restore reads back out of it.
 *
 * The manifest is the only record of how much a backup was meant to hold, and restore refuses a file
 * whose entries do not match it - so a field written by one function and not read by the other is not a
 * cosmetic loss: it is a restore that refuses a whole backup, or one that accepts a file it cannot
 * actually restore. Same shape as StepKeySetsTest, for the backup pair.
 *
 * Written and not run: there is no kotlinc in the environment this was written in, and CI compiles
 * without running tests.
 */
class BackupManifestTest {

    private val summary = Backup.Summary(
        format = Backup.FORMAT,
        rows = 7,
        images = 9,
        files = 16,
        bytes = 1_234_567L,
        versionCode = 1687L,
        versionName = "0.6",
        created = "2026-12-30 18:30:00"
    )

    @Test
    fun everyFieldTheWriterWritesIsTheFieldTheReaderReads() {
        val text = Backup.manifestOf(summary).toString()
        val back = Backup.parseManifest(text)
        assertNotNull("the app's own manifest was refused by the app's own reader", back)
        assertEquals(summary, back)
    }

    @Test
    fun aManifestThatNamesAnotherAppIsRefused() {
        val text = JSONObject(Backup.manifestOf(summary).toString())
            .put("app", "com.example.other")
            .toString()
        assertNull("a zip from another app was read as one of ours", Backup.parseManifest(text))
    }

    @Test
    fun aManifestFromBeforeTheKeyExistedIsStillOurs() {
        val text = JSONObject(Backup.manifestOf(summary).toString()).apply { remove("app") }.toString()
        assertNotNull("a backup written before the key existed stopped restoring", Backup.parseManifest(text))
    }

    @Test
    fun aFormatWeCannotReadIsRefused() {
        assertNull(Backup.parseManifest(JSONObject().put("format", 0).toString()))
        assertNull(Backup.parseManifest(JSONObject().put("format", Backup.FORMAT + 1).toString()))
    }
}
