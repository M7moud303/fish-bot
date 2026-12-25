package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.EventRecorder
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.GameProfiles
import com.fishbot.store.SharedStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * Accepting the picture the bot found.
 *
 * The press is about the row in front of him, so it changes that row and nothing else: a step that
 * borrowed a shared entry stops borrowing and gets its own picture, and everything the step knows
 * about itself - where he pressed, how well it scored - is untouched. A failure partway leaves the
 * row exactly as it was, because a step pointing at a picture that is not there is worse than a
 * step that still fails.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventCandidateTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
    }

    private fun steps(n: Int): List<EventRecorder.Step> = (0 until n).map { i ->
        EventRecorder.Step("step-$i", Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888), 1)
    }

    private fun candidate(): File {
        val file = File(context.cacheDir, "candidate.png")
        val bmp = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        for (x in 0 until 24) for (y in 0 until 24) bmp.setPixel(x, y, 0xFF00FF00.toInt())
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    /** Puts a `ref` on one step of the row, as a step that borrows a shared entry would carry. */
    private fun borrow(rowId: String, stepId: String) {
        val file = File(SharedStore.windowDir(context), "$rowId.json")
        val json = JSONObject(file.readText())
        val path = json.getJSONArray("path")
        for (i in 0 until path.length()) {
            val o = path.getJSONObject(i)
            if (o.optString("id") == stepId) o.put("ref", "shared-entry")
        }
        file.writeText(json.toString(2))
    }

    @Test
    fun acceptingReplacesThatStepsPictureAndStopsItBorrowing() {
        val id = "candidate-row"
        EventRows.rename(context, id, "صف")
        assertTrue(EventRows.saveSteps(context, id, "", EventRows.KIND_PATH, steps(3)))
        borrow(id, "path-1")
        val before = EventRows.get(context, id)!!
        val pressedAt = before.path[1].pressX to before.path[1].pressY

        val file = candidate()
        assertTrue("the accept must land", EventRows.acceptCandidate(context, id, "path-1", file))

        val after = EventRows.get(context, id)!!
        assertEquals("every step is still there", 3, after.path.size)
        assertNull("the step stopped borrowing", after.path[1].ref)
        assertTrue(
            "the step's picture is the row's own copy",
            after.path[1].image!!.endsWith("row-$id-path-1.png")
        )
        assertEquals("the picture on disk is the candidate", file.length(), File(after.path[1].image!!).length())
        assertEquals("where he pressed is kept", pressedAt.first, after.path[1].pressX, 0.0001f)
        assertEquals("where he pressed is kept", pressedAt.second, after.path[1].pressY, 0.0001f)
        assertNull("the other steps are not borrowing anything either", after.path[0].ref)
        assertEquals("the order is the order", "path-0", after.path[0].id)
        assertEquals("the order is the order", "path-2", after.path[2].id)
    }

    @Test
    fun aCandidateForAStepThatIsNotThereChangesNothing() {
        val id = "candidate-row-2"
        EventRows.rename(context, id, "صف")
        EventRows.saveSteps(context, id, "", EventRows.KIND_PATH, steps(2))
        val before = File(SharedStore.windowDir(context), "$id.json").readText()

        assertFalse(EventRows.acceptCandidate(context, id, "play-7", candidate()))

        assertEquals(
            "a refused accept leaves the row byte for byte as it was",
            before,
            File(SharedStore.windowDir(context), "$id.json").readText()
        )
    }

    @Test
    fun aMissingCandidateFileIsRefused() {
        val id = "candidate-row-3"
        EventRows.rename(context, id, "صف")
        EventRows.saveSteps(context, id, "", EventRows.KIND_PATH, steps(2))
        assertFalse(EventRows.acceptCandidate(context, id, "path-0", File(context.cacheDir, "not-there.png")))
        assertNotNull(EventRows.get(context, id))
    }
}
