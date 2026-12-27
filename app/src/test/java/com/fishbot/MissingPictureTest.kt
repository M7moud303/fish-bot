package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.GameProfiles
import com.fishbot.store.SharedStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * A mask that is gone is dropped; a picture that is gone is not.
 *
 * A missing mask means "ignore nothing", which is honest and still a working match, so it is dropped
 * silently. A missing picture is a press the flow was built with: the runner stops the run on it
 * (STEP_IMAGE_GONE), and the row has to keep handing the path on for that check to fire. Read as "no
 * picture" it would become a draft the run steps over, which does not remove one press - it moves
 * every press after it onto a screen it was not taught for.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class MissingPictureTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
    }

    @Test
    fun aMissingMaskIsDroppedAndAMissingPictureIsStillHandedOn() {
        val images = SharedStore.imagesDir(context)
        val here = File(images, "row-arena-path-0.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val gone = File(images, "row-arena-path-1.png")
        val maskHere = File(images, "row-arena-path-0.mask.png").apply { writeBytes(byteArrayOf(4, 5)) }
        val maskGone = File(images, "row-arena-path-1.mask.png")
        val row = JSONObject()
            .put("id", "arena")
            .put("name", "الحلبة")
            .put(
                "path",
                JSONArray()
                    .put(JSONObject().put("id", "path-0").put("image", here.absolutePath).put("mask", maskHere.absolutePath))
                    .put(JSONObject().put("id", "path-1").put("image", gone.absolutePath).put("mask", maskGone.absolutePath))
                    .put(JSONObject().put("id", "path-2").put("image", "").put("draft", true))
            )
            .put("play", JSONArray())
        val file = File(SharedStore.windowDir(context), "arena.json")
        file.writeText(row.toString(2))
        val before = file.readText()

        val read = EventRows.get(context, "arena", AccountStore.active(context))!!

        assertEquals("the row did not keep its three steps", 3, read.path.size)
        assertEquals("a step whose picture is there lost it", here.absolutePath, read.path[0].image)
        assertEquals("a mask that is there was dropped", maskHere.absolutePath, read.path[0].mask)
        assertEquals(
            "a step whose picture is gone stopped handing its path on, so the runner cannot stop on it: ${read.path[1].image}",
            gone.absolutePath,
            read.path[1].image
        )
        assertNull("a mask that is gone was handed to the matcher: ${read.path[1].mask}", read.path[1].mask)
        assertNull("a step that never had a picture stopped being a draft", read.path[2].image)
        assertEquals("reading a row rewrote it", before, file.readText())
    }
}
