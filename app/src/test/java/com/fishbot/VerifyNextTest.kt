package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.StepFallback
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.EventStore
import com.fishbot.store.GameProfiles
import com.fishbot.store.SharedStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * A repaired row rehearses once before it presses on its own.
 *
 * A re-cut crop from a failing frame can be the control, or a highlight, or background that happened
 * to sit at the taught box: the resemblance filter is a filter, not a proof. The app's doctrine is
 * that no tap lands where a taught picture did not match, and a repaired picture was never taught.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class VerifyNextTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
    }

    private fun seed(rowId: String) {
        val image = File(SharedStore.imagesDir(context), "row-$rowId-path-0.png").apply { writeBytes(byteArrayOf(1)) }
        File(SharedStore.windowDir(context), "$rowId.json").writeText(
            JSONObject().put("id", rowId).put("name", rowId)
                .put("path", JSONArray().put(JSONObject().put("id", "path-0").put("image", image.absolutePath)))
                .put("play", JSONArray()).toString(2)
        )
    }

    private fun doc(rowId: String) = JSONObject(File(SharedStore.windowDir(context), "$rowId.json").readText())

    @Test
    fun aNeverRepairedRowCarriesNothingAndARepairMakesTheNextRunARehearsal() {
        seed("never")
        assertFalse("a never-repaired row rehearses", EventStore.verifyNext(context, "never"))
        assertFalse("a never-repaired row carries the key", doc("never").has("verifyNext"))

        seed("repaired")
        EventStore.markVerify(context, "repaired")
        assertTrue("a repair did not make the next run a rehearsal", EventStore.verifyNext(context, "repaired"))
        assertTrue("the flag is not on the row itself", doc("repaired").optBoolean("verifyNext", false))
    }

    @Test
    fun onlyACleanPassClearsIt() {
        seed("repaired")
        EventStore.markVerify(context, "repaired")
        assertTrue("a pass that stopped cleared the flag", EventStore.verifyNext(context, "repaired"))

        EventStore.clearVerify(context, "repaired")
        assertFalse("a clean pass did not clear the flag", EventStore.verifyNext(context, "repaired"))
        assertFalse("a clean pass wrote false instead of removing the key", doc("repaired").has("verifyNext"))
    }

    @Test
    fun changingAStepIsARepairAndARefusedChangeIsNot() {
        seed("fallback")
        assertTrue(
            "the fallback change did not land",
            EventRows.setStepFallback(context, "fallback", EventRows.KIND_PATH, "path-0", StepFallback.STOP, AccountStore.active(context))
        )
        assertTrue("changing a fallback did not mark the row", EventStore.verifyNext(context, "fallback"))

        seed("untouched")
        assertFalse(
            "a fallback for a step that is not there was accepted",
            EventRows.setStepFallback(context, "untouched", EventRows.KIND_PATH, "path-7", StepFallback.STOP, AccountStore.active(context))
        )
        assertFalse("a refused repair marked the row", EventStore.verifyNext(context, "untouched"))
    }
}
