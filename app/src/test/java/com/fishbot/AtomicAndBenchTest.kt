package com.fishbot

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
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
 * Two promises about what is on disk: a file is replaced whole or not at all, and an event that
 * failed three runs in a row stops being offered until he teaches it again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AtomicAndBenchTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun eventsFile(eventId: String): File =
        File(AccountStore.eventsDir(context), "$eventId.json").also {
            it.parentFile?.mkdirs()
            it.writeJsonAtomic(JSONObject().put("id", eventId).put("state", "ok").toString())
        }

    @Test
    fun aWriteLeavesNoTempFileBehind() {
        val dir = File(context.cacheDir, "atomic-${System.nanoTime()}").apply { mkdirs() }
        val file = File(dir, "profile.json")
        file.writeJsonAtomic("{\"a\":1}")
        file.writeJsonAtomic("{\"a\":2}")
        assertEquals("{\"a\":2}", file.readText())
        assertFalse("no half-written sibling left behind", File(dir, "profile.json.tmp").exists())
    }

    /**
     * A pass that works from a copy of a file must never write its copy back over a newer one.
     *
     * The startup migration rewrites his taught rows from text it read at the start of the pass,
     * and its failure path used to put that old text back - so a teach landing while the pass ran
     * was undone, silently. These three cases are that rule: unchanged means replace, changed means
     * hands off, and a replacement that does not come out whole restores what was there.
     */
    @Test
    fun aFileThatStillHoldsWhatWasReadIsReplaced() {
        val dir = File(context.cacheDir, "cas-${System.nanoTime()}").apply { mkdirs() }
        val file = File(dir, "row.json")
        file.writeJsonAtomic("{\"a\":1}")

        assertTrue(file.replaceIfUnchanged("{\"a\":1}", "{\"a\":2}"))
        assertEquals("{\"a\":2}", file.readText())
    }

    @Test
    fun aFileThatChangedIsLeftExactlyAsItIs() {
        val dir = File(context.cacheDir, "cas-${System.nanoTime()}").apply { mkdirs() }
        val file = File(dir, "row.json")
        file.writeJsonAtomic("{\"a\":1}")
        file.writeJsonAtomic("{\"a\":3}")          // a teach landed while the pass was running

        assertFalse(file.replaceIfUnchanged("{\"a\":1}", "{\"a\":4}"))
        assertEquals("{\"a\":3}", file.readText())
    }

    @Test
    fun aReplacementThatDoesNotVerifyPutsTheOldBytesBack() {
        val dir = File(context.cacheDir, "cas-${System.nanoTime()}").apply { mkdirs() }
        val file = File(dir, "row.json")
        file.writeJsonAtomic("{\"a\":5}")

        assertFalse(file.replaceIfUnchanged("{\"a\":5}", "{\"a\":6}") { false })
        assertEquals("{\"a\":5}", file.readText())
    }

    @Test
    fun aFailedWriteKeepsTheOldFileIntact() {
        val dir = File(context.cacheDir, "atomic-${System.nanoTime()}").apply { mkdirs() }
        val file = File(dir, "profile.json")
        file.writeJsonAtomic("{\"a\":1}")
        // A read-only directory makes the new write fail the way a full disk would: the temp file
        // cannot be created, so nothing can replace the real one. The old simulation put a
        // directory on the temp path, which only worked while the temp name was fixed.
        assertTrue("could not make the directory read-only", dir.setWritable(false))
        try {
            file.writeJsonAtomic("{\"a\":2}")
        } catch (_: Exception) {
        } finally {
            dir.setWritable(true)
        }
        assertEquals("the old file is still the one on disk", "{\"a\":1}", file.readText())
    }

    @Test
    fun threeFailuresInARowBenchTheEvent() {
        val id = "row-raid"
        eventsFile(id)
        assertFalse(EventStore.isBenched(context, id))
        EventStore.noteFailure(context, id, "الخطوة مش ظهرت")
        EventStore.noteFailure(context, id, "الخطوة مش ظهرت")
        assertFalse("two is not three", EventStore.isBenched(context, id))
        assertEquals(2, EventStore.consecutiveFailures(context, id))
        EventStore.noteFailure(context, id, "الخطوة مش ظهرت")
        assertTrue(EventStore.isBenched(context, id))
    }

    @Test
    fun aSuccessBreaksTheStreakAndClearsTheBench() {
        val id = "row-raid"
        eventsFile(id)
        repeat(3) { EventStore.noteFailure(context, id, "مش ظهرت") }
        assertTrue(EventStore.isBenched(context, id))
        EventStore.noteSuccess(context, id)
        assertEquals(0, EventStore.consecutiveFailures(context, id))
        assertFalse(EventStore.isBenched(context, id))
    }

    @Test
    fun aNewTeachTakesTheEventOffTheBench() {
        val id = "row-raid"
        eventsFile(id)
        repeat(3) { EventStore.noteFailure(context, id, "مش ظهرت") }
        assertTrue(EventStore.isBenched(context, id))
        EventStore.clearBench(context, id)
        assertFalse(EventStore.isBenched(context, id))
        assertEquals("a cleared row is trusted again", false, EventStore.isUnderReview(context, id))
    }
}
