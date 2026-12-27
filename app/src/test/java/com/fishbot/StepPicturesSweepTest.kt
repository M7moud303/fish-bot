package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.GameProfiles
import com.fishbot.store.GlobalEvents
import com.fishbot.safety.SafetyLog
import com.fishbot.store.RowPictures
import com.fishbot.store.SharedStore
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
 * The sweep counts the pictures nothing names, and deletes nothing while it counts.
 *
 * A step's picture is named by row, side and slot, so a re-teach that comes back with fewer steps
 * leaves the old tail behind for ever, and a step that lost its mask leaves the mask. Those files
 * were never deleted: his storage grew with every re-teach. Deletion is unrecoverable, so it is off
 * until the count has been read on his phone. These tests hold both halves: the number the sweep
 * reports is the orphans and not something still named, and every picture something still names
 * survives - the steps the row still has, the other side, a row whose id starts the same way, and
 * the undo file that keeps a dropped step whole.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StepPicturesSweepTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
    }

    private fun picture(name: String): File =
        File(SharedStore.imagesDir(context), name).apply { writeBytes(byteArrayOf(1, 2, 3)) }

    private fun writeRow(id: String, name: String, json: JSONObject) {
        File(SharedStore.windowDir(context), "$id.json").writeText(json.toString(2))
        GlobalEvents.put(context, name, json, AccountStore.active(context))
    }

    @Test
    fun thePicturesOfStepsThatAreGoneGoAndEverythingStillNamedStays() {
        val p0 = picture("row-arena-path-0.png")
        val p0mask = picture("row-arena-path-0.mask.png")
        val p1 = picture("row-arena-path-1.png")
        val tail2 = picture("row-arena-path-2.png")
        val tail2mask = picture("row-arena-path-2.mask.png")
        val tail3 = picture("row-arena-path-3.png")
        val play0 = picture("row-arena-play-0.png")
        val other = picture("row-arena-hard-path-0.png")

        // The row as it is after a re-teach that came back with two steps instead of four.
        writeRow(
            "arena",
            "الحلبة",
            JSONObject()
                .put("id", "arena")
                .put("name", "الحلبة")
                .put(
                    "path",
                    JSONArray()
                        .put(JSONObject().put("id", "path-0").put("image", p0.absolutePath).put("mask", p0mask.absolutePath))
                        .put(JSONObject().put("id", "path-1").put("image", p1.absolutePath))
                )
                .put("play", JSONArray().put(JSONObject().put("id", "play-0").put("image", play0.absolutePath)))
        )
        // A step he dropped from the end, kept only by its undo file.
        File(File(context.filesDir, "undo").apply { mkdirs() }, "arena-path-3-1700000000000.json").writeText(
            JSONObject()
                .put("rowId", "arena")
                .put("kind", "path")
                .put("step", JSONObject().put("id", "path-3").put("image", tail3.absolutePath))
                .toString(2)
        )

        val found = RowPictures.sweep(context, "arena", EventRows.KIND_PATH, AccountStore.active(context))

        assertEquals("the sweep found the wrong number of pictures nothing names", 2, found)
        assertTrue("the sweep deleted a picture while it is only counting", tail2.exists() && tail2mask.exists())
        val log = SafetyLog.read(context)
        assertTrue(
            "the count is not one readable line in the log: ${log.lines().filter { it.isNotBlank() }}",
            log.contains("2 nothing names") && log.contains("counting only")
        )
        assertTrue("the picture of a step the row still has was deleted", p0.exists() && p1.exists())
        assertTrue("the mask of a step the row still has was deleted", p0mask.exists())
        assertTrue("a picture an undo file names was deleted", tail3.exists())
        assertTrue("the other side of the same row was swept", play0.exists())
        assertTrue("a row whose id starts the same way was swept", other.exists())
    }

    @Test
    fun aRemovedRowTakesItsPicturesAndLeavesWhatAnUndoFileNeeds() {
        val p0 = picture("row-arena-path-0.png")
        val play0 = picture("row-arena-play-0.png")
        val dropped = picture("row-arena-path-9.png")
        writeRow(
            "arena",
            "الحلبة",
            JSONObject()
                .put("id", "arena")
                .put("name", "الحلبة")
                .put("path", JSONArray().put(JSONObject().put("id", "path-0").put("image", p0.absolutePath)))
                .put("play", JSONArray().put(JSONObject().put("id", "play-0").put("image", play0.absolutePath)))
        )
        File(File(context.filesDir, "undo").apply { mkdirs() }, "arena-path-9-1700000000000.json").writeText(
            JSONObject().put("step", JSONObject().put("id", "path-9").put("image", dropped.absolutePath)).toString(2)
        )

        assertTrue("the row was not removed", EventRows.remove(context, "arena"))

        assertTrue("removing a row deleted a picture while it is only counting", p0.exists() && play0.exists())
        assertTrue("the undo file's picture was touched", dropped.exists())
    }

    @Test
    fun aRowThatWillNotReadKeepsItsPictures() {
        val p0 = picture("row-hall-path-0.png")
        File(SharedStore.windowDir(context), "hall.json").writeText("{ not json")

        val gone = RowPictures.sweep(context, "hall", EventRows.KIND_PATH, AccountStore.active(context))

        assertEquals("a row that will not read was counted anyway", 0, gone)
        assertTrue("a row that will not read lost its pictures", p0.exists())
    }
}
