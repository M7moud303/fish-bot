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

    @Test
    fun aBackupFromANewerBuildIsOursEvenThoughItCannotBeRead() {
        // The path the versionCode comment in app/build.gradle.kts says happens: update, take a backup,
        // install an older build. parseManifest answers null for a newer format - and the page then told
        // him his own file was not one of the app's, so he threw away the backup he needed.
        val newer = org.json.JSONObject()
            .put("format", com.fishbot.store.Backup.FORMAT + 1)
            .put("app", "com.fishbot")
            .put("versionCode", 1730L)
            .put("versionName", "0.7")
            .toString()
        org.junit.Assert.assertNull("the full reader still refuses what it cannot read", com.fishbot.store.Backup.parseManifest(newer))
        val header = com.fishbot.store.Backup.manifestHeader(newer)
        org.junit.Assert.assertNotNull("but it is ours, and the page has to be able to say so", header)
        org.junit.Assert.assertEquals(com.fishbot.store.Backup.FORMAT + 1, header!!.format)
        org.junit.Assert.assertTrue(header.buildText(), header.buildText().contains("1730"))
    }

    @Test
    fun aFileThatIsNotABackupIsStillRefusedByBothReaders() {
        val other = org.json.JSONObject().put("format", 1).put("app", "com.other.app").toString()
        org.junit.Assert.assertNull(com.fishbot.store.Backup.manifestHeader(other))
        val noFormat = org.json.JSONObject().put("app", "com.fishbot").toString()
        org.junit.Assert.assertNull(com.fishbot.store.Backup.manifestHeader(noFormat))
        org.junit.Assert.assertNull(com.fishbot.store.Backup.manifestHeader("not json"))
    }
}
