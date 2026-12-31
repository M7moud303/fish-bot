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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * A step accepted on a new picture starts clean.
 *
 * Accepting a candidate is the same repair as replacing a step by hand: the picture the step matches
 * is a different one now, so the scores, attempts and warnings measured on the old picture are not
 * about it. The manual repair cleared them; this path kept them, so a control re-taught on a new
 * screen carried the old screen's bar with it - the one thing the repair exists to prevent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class CandidateClearsHistoryTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
    }

    private fun teachOneStepWithHistory(): File {
        val images = SharedStore.imagesDir(context)
        val old = File(images, "row-arena-path-0.png").apply { writeBytes(byteArrayOf(9, 9, 9, 9)) }
        val row = JSONObject()
            .put("id", "arena")
            .put("name", "الحلبة")
            .put(
                "path",
                JSONArray().put(
                    JSONObject()
                        .put("id", "path-0")
                        .put("image", old.absolutePath)
                        .put("seen", 0.93)
                        .put("record", JSONObject().put("attempts", 3).put("hits", 3).put("best", 0.95))
                        .put("fragile", true)
                        .put("anchor", "الصورة القديمة")
                        .put("control", "deadbeef:tap")
                )
            )
            .put("play", JSONArray())
        File(SharedStore.windowDir(context), "arena.json").writeText(row.toString(2))
        return old
    }

    private fun candidate(): File =
        File(context.filesDir, "candidate.png").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6)) }

    @Test
    fun anAcceptedCandidateClearsWhatWasMeasuredOnTheOldPicture() {
        val old = teachOneStepWithHistory()

        assertTrue(
            "the candidate was not accepted",
            EventRows.acceptCandidate(context, "arena", "path-0", candidate(), AccountStore.active(context), keepBorrow = false)
        )

        val step = JSONObject(File(SharedStore.windowDir(context), "arena.json").readText())
            .optJSONArray("path")!!.optJSONObject(0)!!
        assertEquals("the step does not point at the picture he accepted", old.absolutePath, step.optString("image"))
        assertTrue(
            "the picture on disk is not the candidate's: ${old.readBytes().toList()}",
            old.readBytes().toList() == candidate().readBytes().toList()
        )
        assertFalse("the score measured on the old picture survived", step.has("seen"))
        assertFalse("the record measured on the old picture survived", step.has("record"))
        assertFalse("the old picture's warning survived", step.has("fragile"))
        assertFalse("the old picture's note survived", step.has("anchor"))
        // The numbers measured on the old picture do not survive as numbers either: this path has no crop, so
        // nothing was measured on the new one, and -1 is the writer's sentinel for "no reading" rather than a
        // share of zero that the fragile verdict would honour.
        assertEquals("the old picture's stillness survived", -1.0, step.optDouble("stable", 0.0), 0.0)
        assertEquals("the old picture's near share survived", -1.0, step.optDouble("stableNear", 0.0), 0.0)
        assertFalse("the key naming the old picture's control survived", step.has("control"))
        assertEquals("the step lost its id", "path-0", step.optString("id"))
    }

    @Test
    fun aCandidateForAStepThatIsNotThereChangesNothing() {
        teachOneStepWithHistory()
        val before = File(SharedStore.windowDir(context), "arena.json").readText()

        assertFalse(
            "a candidate for a step that is not in the row was accepted",
            EventRows.acceptCandidate(context, "arena", "path-7", candidate(), AccountStore.active(context), keepBorrow = false)
        )
        assertEquals("a refused candidate changed the row", before, File(SharedStore.windowDir(context), "arena.json").readText())
    }
}
