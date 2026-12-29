package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.StepAction
import com.fishbot.store.EventRows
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
 * One step can be dropped, and the two that must not be are refused.
 *
 * The first step's picture is how the bot recognises the event at all, and the last step is the press
 * that ends the stage: a row with either one gone does not work, so the store refuses them itself
 * rather than trusting the page not to offer them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StepDropTest {

    private lateinit var context: Context
    private lateinit var file: File

    private fun step(index: Int) = JSONObject()
        .put("id", "path-$index")
        .put("image", "/tmp/row-path-$index.png")
        .put("action", "tap")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val dir = com.fishbot.store.SharedStore.windowDir(context).apply { mkdirs() }
        file = File(dir, "row-underwater.json")
        val path = JSONArray()
        for (i in 0 until 4) path.put(step(i))
        file.writeText(
            JSONObject()
                .put("id", "row-underwater")
                .put("name", "الغواصة")
                .put("path", path)
                .toString()
        )
    }

    private fun ids(): List<String> {
        val array = JSONObject(file.readText()).optJSONArray("path")!!
        return (0 until array.length()).map { array.getJSONObject(it).getString("id") }
    }

    @Test
    fun aTaughtRowKeepsWhereHePressedInsideThePicture() {
        // The press fraction is the only number that says where inside the picture his finger was: the
        // runner presses the centre of whatever it matched without it, and the centre of the picture
        // can be about 110 screen pixels from his finger. The row writer and the row reader both
        // dropped the key, so a taught row ran with "not measured" however carefully he taught it.
        val bitmap = android.graphics.Bitmap.createBitmap(40, 40, android.graphics.Bitmap.Config.ARGB_8888)
        val step = com.fishbot.record.EventRecorder.Step(
            "step-0", bitmap, 1, pressFx = 0.25f, pressFy = 0.75f
        )
        assertTrue(EventRows.saveSteps(context, "row-frac", "اسم", "path", listOf(step)))
        val row = EventRows.get(context, "row-frac")!!
        assertEquals(0.25f, row.path[0].pressFx, 1e-6f)
        assertEquals(0.75f, row.path[0].pressFy, 1e-6f)
    }

    @Test
    fun aBorrowedStepKeepsWhereHePressedEvenWhenItsOwnPictureIsGone() {
        // A shared step is the library's picture with the row's meaning, and the library has no press
        // point: a LibraryStep carries the picture, the action and the timing, not where his finger was.
        // So a row that borrowed the entry whole - which is what happened whenever its own copy of the
        // picture was not on disk - read back as "not measured", and the run pressed the centre of the
        // match, up to about 110 screen pixels from his finger. Where he pressed is the row's fact and it
        // is still in the row file, so it has to survive the borrow.
        val picture = File(context.filesDir, "shared-press.png").apply {
            java.io.FileOutputStream(this).use { out ->
                android.graphics.Bitmap.createBitmap(20, 20, android.graphics.Bitmap.Config.ARGB_8888)
                    .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            }
        }
        val entry = com.fishbot.store.StepLibrary.put(context, "دوس", picture)!!
        val dir = com.fishbot.store.SharedStore.windowDir(context).apply { mkdirs() }
        File(dir, "row-borrowed.json").writeText(
            JSONObject()
                .put("id", "row-borrowed")
                .put("name", "مستعار")
                .put(
                    "path",
                    JSONArray().put(
                        JSONObject()
                            .put("id", "path-0")
                            // A path that is not on disk: the case the library's picture exists for.
                            .put("image", "/tmp/row-borrowed-gone.png")
                            .put("ref", entry.id)
                            .put("action", "tap")
                            .put("pressFx", 0.25)
                            .put("pressFy", 0.75)
                    )
                )
                .toString()
        )

        val step = EventRows.get(context, "row-borrowed")!!.path[0]
        assertEquals("the borrowed step lost where he pressed", 0.25f, step.pressFx, 1e-6f)
        assertEquals("the borrowed step lost where he pressed", 0.75f, step.pressFy, 1e-6f)
        assertEquals("the library's picture was not the one used", entry.image, step.image)
    }

    @Test
    fun aRowTaughtBeforeTheFixReadsItsLastStepAsThePressItWas() {
        // Every row on his phone written before the row writer stopped doing it carries "finished" on
        // its last step, and this reader turned that into "seen it, end the event" with no tap - so the
        // last thing he pressed in those rows was never pressed by the bot. The old value is read as
        // the press it was on the last step, and as the end marker it always meant anywhere else.
        val json = JSONObject(file.readText())
        val array = json.getJSONArray("path")
        array.getJSONObject(array.length() - 1).put("action", "finished")
        array.getJSONObject(0).put("action", "finished")
        json.put("path", array)
        file.writeText(json.toString())

        val row = EventRows.get(context, "row-underwater")!!
        assertEquals(StepAction.TAP, row.path.last().action)
        assertEquals(StepAction.FINISHED, row.path[0].action)
    }

    @Test
    fun aMiddleStepIsDroppedAndKeptInAnUndoFile() {
        val result = EventRows.dropStep(context, "row-underwater", "path", "path-1")

        assertEquals(EventRows.StepDrop.DROPPED, result)
        assertEquals(listOf("path-0", "path-2", "path-3"), ids())
        val undo = File(context.filesDir, "undo").listFiles()?.singleOrNull()
        assertTrue("the dropped step is kept", undo != null && undo.readText().contains("path-1"))
        // The pictures keep their names: a step's image is named by its index, so renumbering would
        // rewrite every picture after it while a run may be matching against them.
        val remaining = JSONObject(file.readText()).optJSONArray("path")!!
        assertEquals("/tmp/row-path-2.png", remaining.getJSONObject(1).getString("image"))
    }

    @Test
    fun theFirstStepIsRefused() {
        assertEquals(EventRows.StepDrop.ENTRY, EventRows.dropStep(context, "row-underwater", "path", "path-0"))
        assertEquals(4, ids().size)
    }

    @Test
    fun theLastStepIsRefused() {
        assertEquals(EventRows.StepDrop.DROPPED, EventRows.dropStep(context, "row-underwater", "path", "path-1"))
        assertEquals(EventRows.StepDrop.DROPPED, EventRows.dropStep(context, "row-underwater", "path", "path-2"))
        // One press left: it ends the stage, so it stays.
        assertEquals(EventRows.StepDrop.LAST, EventRows.dropStep(context, "row-underwater", "path", "path-3"))
        assertEquals(listOf("path-0", "path-3"), ids())
    }

    @Test
    fun aStepThatIsNotThereIsSaidSo() {
        assertEquals(EventRows.StepDrop.MISSING, EventRows.dropStep(context, "row-underwater", "path", "path-9"))
        assertEquals(4, ids().size)
    }
}
