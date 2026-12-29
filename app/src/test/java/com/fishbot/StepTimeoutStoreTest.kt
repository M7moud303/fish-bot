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
 * A step's wait can be set by hand, and the reset puts the taught number back.
 *
 * The runner has honoured a hand-set timeout since the field existed (EventRows.timeoutInForce, read
 * where the step is built), and nothing could write one: the two setters had no caller anywhere, so the
 * only way to change a step's wait was to teach the whole event again. This is the store half of the
 * press that now writes them - the page's dialog calls exactly these two.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StepTimeoutStoreTest {

    private lateinit var context: Context
    private lateinit var file: File
    private lateinit var picture: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
        picture = File(SharedStore.imagesDir(context), "row-arena-path-0.png").apply {
            writeBytes(byteArrayOf(1, 2, 3))
        }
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
                            .put("fallback", "stop")
                    )
                )
                .put("play", JSONArray())
                .toString(2)
        )
    }

    private fun stepJson(): JSONObject =
        JSONObject(file.readText()).optJSONArray("path")!!.optJSONObject(0)!!

    @Test
    fun aNumberHeSetsIsTheOneInForceAndTheResetPutsTheTaughtOneBack() {
        val account = AccountStore.active(context)
        val taught = EventRows.get(context, "arena", account)!!.path[0].timeoutMs
        assertTrue("the fixture has no taught timeout to fall back to", taught > 0L)

        assertTrue(
            "the number was not written",
            EventRows.setStepTimeout(context, "arena", EventRows.KIND_PATH, "path-0", 20_000L, account)
        )

        val set = EventRows.get(context, "arena", account)!!.path[0]
        assertEquals("his number is not the one in force", 20_000L, set.timeoutMs)
        assertEquals("the loader does not know the number is his", 20_000L, set.timeoutOverrideMs)
        assertEquals("the write took the step's fallback with it", StepFallback.STOP, set.fallback)
        assertEquals("the write took the step's picture with it", picture.absolutePath, set.image)

        assertTrue(
            "the reset did not write",
            EventRows.clearStepTimeout(context, "arena", EventRows.KIND_PATH, "path-0", account)
        )

        val reset = EventRows.get(context, "arena", account)!!.path[0]
        assertEquals("the override outlived the reset", 0L, reset.timeoutOverrideMs)
        assertEquals("the taught number did not come back", taught, reset.timeoutMs)
    }

    @Test
    fun aNumberOutsideTheBoundsIsRefusedAndNothingIsWritten() {
        val account = AccountStore.active(context)
        assertTrue(
            "a usable number was refused",
            EventRows.setStepTimeout(context, "arena", EventRows.KIND_PATH, "path-0", 20_000L, account)
        )
        assertFalse(
            "under the floor was written",
            EventRows.setStepTimeout(
                context, "arena", EventRows.KIND_PATH, "path-0",
                EventRows.MIN_TIMEOUT_MS - 1L, account
            )
        )
        assertFalse(
            "over the ceiling was written",
            EventRows.setStepTimeout(
                context, "arena", EventRows.KIND_PATH, "path-0",
                EventRows.MAX_TIMEOUT_MS + 1L, account
            )
        )
        assertEquals(
            "a refused number changed the row",
            20_000L,
            EventRows.get(context, "arena", account)!!.path[0].timeoutOverrideMs
        )
    }
}
