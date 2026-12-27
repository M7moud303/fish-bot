package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.StepFallback
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.GameProfiles
import com.fishbot.store.SharedStore
import org.json.JSONArray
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
 * One step's timeout can be set, and setting it touches nothing else.
 *
 * A step's timeout was fixed at teach time and never written again: the only way to change the number
 * that decides whether a step waits long enough was to re-teach the event and hesitate deliberately
 * at that step. A value outside the bounds a teach would write is refused, not clamped.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StepTimeoutTest {

    private lateinit var context: Context
    private lateinit var file: File
    private lateinit var picture: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
        picture = File(SharedStore.imagesDir(context), "row-arena-path-0.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        file = File(SharedStore.windowDir(context), "arena.json")
        file.writeText(
            JSONObject()
                .put("id", "arena")
                .put("name", "الحلبة")
                .put(
                    "path",
                    JSONArray().put(
                        JSONObject()
                            .put("id", "path-0")
                            .put("image", picture.absolutePath)
                            .put("timeoutMs", 15000)
                            .put("fallback", "stop")
                    )
                )
                .put("play", JSONArray())
                .toString(2)
        )
    }

    @Test
    fun aTimeoutIsWrittenAndReadBackAndLeavesTheRestOfTheStepAlone() {
        assertTrue(
            "the timeout was not written",
            EventRows.setStepTimeout(context, "arena", EventRows.KIND_PATH, "path-0", 25_000, AccountStore.active(context))
        )

        val step = EventRows.get(context, "arena", AccountStore.active(context))!!.path[0]
        assertEquals("the loader did not read the new timeout back", 25_000L, step.timeoutMs)
        assertEquals("the write took the step's fallback with it", StepFallback.STOP, step.fallback)
        assertEquals("the write took the step's picture with it", picture.absolutePath, step.image)
    }

    @Test
    fun aTimeoutOutsideTheBoundsATeachWouldWriteIsRefused() {
        val before = file.readText()
        val account = AccountStore.active(context)

        assertFalse(
            "a timeout under the floor was written",
            EventRows.setStepTimeout(context, "arena", EventRows.KIND_PATH, "path-0", EventRows.MIN_TIMEOUT_MS - 1, account)
        )
        assertFalse(
            "a timeout over the ceiling was written",
            EventRows.setStepTimeout(context, "arena", EventRows.KIND_PATH, "path-0", EventRows.MAX_TIMEOUT_MS + 1, account)
        )
        assertEquals("a refused timeout changed the row", before, file.readText())
        assertFalse(
            "a timeout for a step that is not in the row was written",
            EventRows.setStepTimeout(context, "arena", EventRows.KIND_PATH, "path-7", 20_000, account)
        )
    }
}
