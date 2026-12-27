package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.SharedStore
import com.fishbot.store.StepLibrary
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * A shared step's identity is the step, not its picture.
 *
 * The library's id was made from the picture's hash, so a corrected picture could only become a
 * different entry - which no row that borrows the old one would ever read. Accepting a corrected
 * picture therefore dropped the borrow and copied the picture into the one row, and a single reskin
 * of a shared control cost one repair per event, each needing its own run from step 0, with three
 * failed runs benching a row.
 *
 * Repair keeps the entry: same id, same day it was taught, same uses, new picture, new hash, and the
 * old picture kept beside it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StepLibraryRepairTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "window").deleteRecursively()
        File(context.filesDir, "steps").deleteRecursively()
        File(context.filesDir, "steps.json").delete()
        File(context.filesDir, "accounts").deleteRecursively()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        StepLibrary.invalidate(context)
    }

    /** A picture with detail in it: a flat one hashes to zero and is never shared. */
    private fun picture(file: File, phase: Int): File {
        val bitmap = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        for (y in 0 until 40) {
            for (x in 0 until 40) {
                val on = ((x / 5) + (y / 5) + phase) % 2 == 0
                bitmap.setPixel(x, y, if (on) 0xFFFFFFFF.toInt() else 0xFF202020.toInt())
            }
        }
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    private fun row(account: String, id: String, name: String, image: File) {
        val dir = File(AccountStore.dir(context, account), "window").apply { mkdirs() }
        val step = JSONObject()
            .put("id", "step-a")
            .put("image", image.absolutePath)
            .put("action", "tap")
        File(dir, "$id.json").writeText(
            JSONObject()
                .put("id", id)
                .put("name", name)
                .put("path", JSONArray().put(step))
                .put("play", JSONArray())
                .toString(2)
        )
    }

    /** Two rows in two accounts, sharing one step, learned into the library by the real pass. */
    private fun twoRowsSharingOneStep(): File {
        AccountStore.add(context)
        val shared = picture(File(AccountStore.imagesDir(context, "acc1"), "door.png"), 0)
        row("acc1", "rowA", "الصيد العادي", shared)
        row("acc2", "rowB", "الصيد بالرمح", shared)
        StepLibrary.migrate(context)
        return shared
    }

    private fun rowStep(rowId: String, account: String = "acc1"): JSONObject {
        val file = File(AccountStore.dir(context, account), "window/$rowId.json")
        return JSONObject(file.readText()).getJSONArray("path").getJSONObject(0)
    }

    @Test
    fun oneRepairFixesTheStepEveryRowShares() {
        val taught = twoRowsSharingOneStep()
        val before = StepLibrary.all(context).single()
        assertEquals("the pass did not learn the shared step", 2, before.uses)
        val corrected = picture(File(context.cacheDir, "corrected.png"), 1)
        assertNotEquals(StepLibrary.hashOf(corrected.absolutePath), before.hash)

        val accepted = EventRows.acceptCandidate(context, "rowA", "step-a", corrected, "acc1")

        assertTrue("the candidate was not accepted", accepted)
        val after = StepLibrary.all(context).single()
        assertEquals("a repair made a second entry instead of replacing the picture", before.id, after.id)
        assertEquals("the entry no longer points at the corrected picture",
            File(context.filesDir, "steps/${before.id}-r1.png").absolutePath, after.image)
        assertEquals(StepLibrary.hashOf(corrected.absolutePath), after.hash)
        assertEquals("the entry forgot how many rows use it", 2, after.uses)
        assertEquals(before.taughtAt, after.taughtAt)
        assertEquals("the old picture is kept, not deleted", taught.absolutePath, after.prevImage)
        assertTrue("the old picture was deleted", taught.isFile)
        assertEquals("the picture was not replaced", 1, after.rev)

        assertEquals("the row stopped borrowing the step it shares", before.id, rowStep("rowA").optString("ref"))
        assertEquals("the other row lost its borrow", before.id, rowStep("rowB", "acc2").optString("ref"))
        assertEquals("the library still resolves to the old picture",
            File(context.filesDir, "steps/${before.id}-r1.png").absolutePath,
            StepLibrary.resolve(context, before.id)?.image)
    }

    @Test
    fun teachingTheCorrectedPictureAgainDoesNotMakeASecondEntry() {
        twoRowsSharingOneStep()
        val before = StepLibrary.all(context).single()
        val corrected = picture(File(context.cacheDir, "corrected.png"), 1)
        assertTrue(EventRows.acceptCandidate(context, "rowA", "step-a", corrected, "acc1"))

        StepLibrary.put(context, "الخطوة المشتركة", corrected)

        val entries = StepLibrary.all(context)
        assertEquals("the corrected picture became a second entry", 1, entries.size)
        assertEquals(before.id, entries.single().id)
        assertEquals(2, entries.single().uses)
    }

    @Test
    fun aStepWithNoBorrowStillGetsItsOwnPicture() {
        twoRowsSharingOneStep()
        // A row's own step, with no ref: the path that already worked stays exactly as it was.
        val own = picture(File(AccountStore.imagesDir(context, "acc1"), "own.png"), 0)
        val file = File(AccountStore.dir(context, "acc1"), "window/rowA.json")
        val json = JSONObject(file.readText())
        val step = json.getJSONArray("path").getJSONObject(0)
        step.remove("ref")
        step.put("id", "step-own")
        step.put("image", own.absolutePath)
        file.writeText(json.toString(2))
        StepLibrary.invalidate(context)
        val corrected = picture(File(context.cacheDir, "corrected2.png"), 1)

        assertTrue(EventRows.acceptCandidate(context, "rowA", "step-own", corrected, "acc1"))

        val stepAfter = rowStep("rowA")
        assertEquals("a step with no borrow must not gain one", "", stepAfter.optString("ref"))
        assertTrue("the row did not take its own copy of the picture",
            File(stepAfter.getString("image")).isFile)
        assertTrue("the library grew for a step that borrows nothing", StepLibrary.all(context).size <= 1)
    }
}
