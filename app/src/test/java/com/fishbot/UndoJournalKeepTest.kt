package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.GameProfiles
import com.fishbot.store.SharedStore
import com.fishbot.store.UndoJournal
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The undo folder stays bounded, and the record of the drop he just made is the one that survives.
 *
 * Every drop and every replacement writes one file into `filesDir/undo` and nothing ever read,
 * listed or deleted that folder, so it grew for the life of the install. Undo is a real feature
 * waiting for a decision from him, not a defect - the writing stays, and these tests hold only that
 * one row keeps its newest twenty records, that a row whose id starts the same way keeps all of
 * its own, and that a file which will not read is never deleted.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class UndoJournalKeepTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
        UndoJournal.dir(context).deleteRecursively()
    }

    private fun record(rowId: String, stepId: String, at: Long): File =
        File(UndoJournal.dir(context), "$rowId-$stepId-$at.json").apply {
            writeText(
                JSONObject()
                    .put("rowId", rowId)
                    .put("kind", EventRows.KIND_PATH)
                    .put("removedAt", at)
                    .put("step", JSONObject().put("id", stepId))
                    .toString(2)
            )
        }

    /** The records of one row, told apart from another row whose id starts the same way. */
    private fun recordsOf(rowId: String): List<File> = UndoJournal.dir(context).listFiles().orEmpty().filter { file ->
        try {
            JSONObject(file.readText()).optString("rowId") == rowId
        } catch (e: Exception) {
            false
        }
    }

    @Test
    fun aRowKeepsItsNewestTwentyRecordsAndTheOldestGo() {
        val base = 1_700_000_000_000L
        for (i in 0 until 25) record("arena", "path-$i", base + i)

        val gone = UndoJournal.keep(context, "arena")

        assertEquals("the row was not pruned to its limit", 5, gone)
        val left = recordsOf("arena").map { it.name }.sorted()
        assertEquals("the row does not keep twenty records: $left", 20, left.size)
        assertTrue("the newest record did not survive: $left", left.any { it.startsWith("arena-path-24-") })
        assertTrue("the oldest record is still there: $left", left.none { it.startsWith("arena-path-0-") })
    }

    @Test
    fun aRowWhoseIdStartsWithTheSameWayKeepsItsOwn() {
        val base = 1_700_000_000_000L
        for (i in 0 until 25) record("arena", "path-$i", base + i)
        for (i in 0 until 25) record("arena-hard", "path-$i", base + i)

        UndoJournal.keep(context, "arena")

        assertEquals(
            "pruning one row took the records of the row whose id starts the same way",
            25,
            recordsOf("arena-hard").size
        )
    }

    @Test
    fun aRecordThatWillNotReadIsLeftAloneAndASecondPruneDeletesNothing() {
        val base = 1_700_000_000_000L
        for (i in 0 until 25) record("arena", "path-$i", base + i)
        val broken = File(UndoJournal.dir(context), "arena-broken.json").apply { writeText("{ not json") }

        UndoJournal.keep(context, "arena")

        assertTrue("a record that will not read was deleted", broken.exists())
        assertEquals("the row does not keep twenty records", 20, recordsOf("arena").size)
        assertEquals("pruning again deleted something", 0, UndoJournal.keep(context, "arena"))
    }

    @Test
    fun aDropWritesItsRecordAndKeepsTheRowAtTheLimit() {
        val base = 1_700_000_000_000L
        for (i in 0 until 25) record("arena", "path-$i", base + i)
        File(SharedStore.windowDir(context), "arena.json").writeText(
            JSONObject()
                .put("id", "arena")
                .put("name", "الحلبة")
                .put(
                    "path",
                    JSONArray()
                        .put(JSONObject().put("id", "path-0").put("image", ""))
                        .put(JSONObject().put("id", "path-1").put("image", ""))
                        .put(JSONObject().put("id", "path-2").put("image", ""))
                )
                .put("play", JSONArray())
                .toString(2)
        )

        assertEquals(
            "the drop did not land",
            EventRows.StepDrop.DROPPED,
            EventRows.dropStep(context, "arena", EventRows.KIND_PATH, "path-1", AccountStore.active(context))
        )

        val left = recordsOf("arena")
        assertEquals("a drop left the row over its limit: ${left.map { it.name }}", 20, left.size)
        assertTrue(
            "the record of the drop he just made is not there: ${left.map { it.name }}",
            left.any { it.name.startsWith("arena-path-1-") }
        )
    }
}
