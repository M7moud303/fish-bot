package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.MatchThreshold
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.EventStore
import com.fishbot.store.SharedStore
import com.fishbot.store.StepLibrary
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    /**
     * A picture with detail in it: a flat one hashes to zero and is never shared.
     *
     * The block size changes with the phase as well as the parity, because parity alone only gives
     * two patterns - and two patterns that differ by an even phase would hash the same.
     */
    private fun picture(file: File, phase: Int): File {
        val block = if (phase % 2 == 0) 5 else 4
        val bitmap = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        for (y in 0 until 40) {
            for (x in 0 until 40) {
                val on = ((x / block) + (y / block) + phase) % 2 == 0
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

    /** A row in the shared folder, which is where a taught row actually lives. */
    private fun sharedRow(id: String, name: String, image: File) {
        val dir = SharedStore.windowDir(context).apply { mkdirs() }
        val step = JSONObject().put("id", "step-a").put("image", image.absolutePath).put("action", "tap")
        File(dir, "$id.json").writeText(
            JSONObject()
                .put("id", id)
                .put("name", name)
                .put("path", JSONArray().put(step))
                .put("play", JSONArray())
                .toString(2)
        )
    }

    private fun rowStep(rowId: String, account: String = "acc1"): JSONObject {
        val file = File(AccountStore.dir(context, account), "window/$rowId.json")
        return JSONObject(file.readText()).getJSONArray("path").getJSONObject(0)
    }

    @Test
    fun aRepairLeavesTheOldPicturesMeasurementsWithIt() {
        val shared = twoRowsSharingOneStep()
        val id = StepLibrary.all(context).single().id
        // A real reading and a real history first: learned by the migration pass, an entry carries no numbers, and a
        // sentinel asserted on a sentinel proves nothing.
        assertTrue(
            StepLibrary.put(
                context, name = "الباب", picture = shared, stable = 0.9, stableNear = 0.9
            ) != null
        )
        StepLibrary.noteScore(context, id, 0.95, MatchThreshold.STEP)
        StepLibrary.noteScore(context, id, 0.80, MatchThreshold.STEP)
        val before = StepLibrary.all(context).single()
        assertEquals(0.9, before.stable, 0.0)
        assertEquals(0.9, before.stableNear, 0.0)
        assertTrue("the entry was not made fragile", before.fragile)
        assertEquals("the entry has no best score to lose", 0.95, before.seen, 0.0)
        assertTrue("the entry has no note to lose", before.anchor.isNotBlank())
        // What the runner reads before the repair: a step pressed on the first match, on the old picture's word.
        assertTrue(MatchThreshold.storedFragile(0.9f, 0.9f, true))

        val corrected = picture(File(context.cacheDir, "corrected-measured.png"), 1)
        assertTrue(EventRows.acceptCandidate(context, "rowA", "step-a", corrected, "acc1"))
        val after = StepLibrary.all(context).single()

        // The numbers were measured on the crop that was just replaced, so they go with it - as the writer's own
        // sentinel, not as a measured zero, and not as the old picture's 0.9 that every row borrowing the step would
        // read as a reading of the new art.
        assertEquals("the old picture's stillness survived", -1.0, after.stable, 0.0)
        assertEquals("the old picture's near share survived", -1.0, after.stableNear, 0.0)
        assertFalse("the old picture's verdict survived", after.fragile)
        assertEquals("the old picture's best score survived", -1.0, after.seen, 0.0)
        assertEquals("the old picture's note survived", "", after.anchor)
        assertEquals("the old crop's frame age survived", 0, after.cropAgeMs)
        assertEquals("the old crop's frame gap survived", 0, after.stableGapMs)
        // The verdict a run now reads: nothing was measured, so nothing is fragile - the same answer the row's own
        // repaired step gives.
        assertFalse(MatchThreshold.storedFragile(after.stable.toFloat(), after.stableNear.toFloat(), after.fragile))
        // And what the repair is for still holds: the same entry, the new picture.
        assertEquals(id, after.id)
        assertEquals(1, after.rev)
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

    /**
     * The one call the card makes for «حدّثها في كل الصفوف»: correct the entry, then take every row
     * that was benched for that picture off the bench - and leave the rows that borrowed a different
     * entry exactly where they were.
     */
    @Test
    fun repairingASharedStepTakesEveryRowThatUsesItOffTheBench() {
        val door = picture(File(SharedStore.imagesDir(context), "door.png"), 0)
        val rod = picture(File(SharedStore.imagesDir(context), "rod.png"), 2)
        sharedRow("rowA", "الصيد العادي", door)
        sharedRow("rowB", "الصيد بالرمح", door)
        sharedRow("rowC", "صيد تاني", rod)
        sharedRow("rowD", "صيد تالت", rod)
        StepLibrary.migrate(context)

        val entries = StepLibrary.all(context)
        assertEquals(2, entries.size)
        val doorHash = StepLibrary.hashOf(door.absolutePath)
        val doorEntry = entries.first { it.hash == doorHash }
        val rodEntry = entries.first { it.id != doorEntry.id }
        val doorRef = doorEntry.id
        val rodRef = rodEntry.id
        val rodImage = rodEntry.image
        assertNotEquals(doorRef, rodRef)
        assertEquals("the pass did not learn the shared step", 2, doorEntry.uses)

        for (row in listOf("rowA", "rowB", "rowC", "rowD")) {
            repeat(3) { EventStore.noteFailure(context, row, "الخطوة مش ظهرت") }
            assertTrue("$row is not benched, so the fixture proves nothing", EventStore.isBenched(context, row))
        }

        val corrected = picture(File(context.cacheDir, "corrected.png"), 1)
        assertTrue(EventStore.repairSharedStep(context, doorRef, corrected))

        assertFalse("the row that shares the repaired step is still benched", EventStore.isBenched(context, "rowA"))
        assertFalse("the other row that shares it is still benched", EventStore.isBenched(context, "rowB"))
        assertEquals(0, EventStore.consecutiveFailures(context, "rowA"))
        assertEquals(0, EventStore.consecutiveFailures(context, "rowB"))
        assertTrue("a row that borrowed a different entry was taken off the bench too",
            EventStore.isBenched(context, "rowC"))
        assertTrue(EventStore.isBenched(context, "rowD"))
        assertEquals("the other entry's picture was touched", rodImage,
            StepLibrary.all(context).first { it.id == rodRef }.image)
    }

    /** «الصف ده بس»: this row takes its own picture and stops borrowing. */
    @Test
    fun aRowOnlyCorrectionDropsTheBorrowAndLeavesTheEntryAlone() {
        twoRowsSharingOneStep()
        val entry = StepLibrary.all(context).single()
        val corrected = picture(File(context.cacheDir, "corrected3.png"), 1)

        assertTrue(EventRows.acceptCandidate(context, "rowA", "step-a", corrected, "acc1", keepBorrow = false))

        assertEquals("the row is still borrowing", "", rowStep("rowA").optString("ref"))
        assertTrue("the row did not take its own copy", File(rowStep("rowA").getString("image")).isFile)
        assertEquals("the shared entry was repaired for everyone instead of this row only",
            entry.image, StepLibrary.all(context).single().image)
    }

    @Test
    fun aRowsReadThatFailsLeavesTheLibraryAlone() {
        twoRowsSharingOneStep()
        val before = StepLibrary.all(context).single()
        val corrected = picture(File(context.cacheDir, "corrected-unread.png"), 1)
        assertNotEquals(StepLibrary.hashOf(corrected.absolutePath), before.hash)
        // A rows read that throws: the active account's key holds an int, so AccountStore.active throws inside
        // EventRows.list before it can return a row.
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit()
            .putInt("active", 7).commit()

        val done = EventStore.repairSharedStep(context, before.id, corrected)

        assertFalse("a repair that could not read the rows reported success", done)
        val after = StepLibrary.all(context).single()
        assertEquals("the entry was replaced while the rows were unread", before.image, after.image)
        assertEquals("the hash moved on a repair that never happened", before.hash, after.hash)
        assertEquals("the rev moved on a repair that never happened", 0, after.rev)
        assertFalse(
            "a picture was copied into the library folder",
            File(context.filesDir, "steps/${before.id}-r1.png").exists()
        )
        assertEquals("and no previous picture was recorded for a repair that never happened", before.prevImage, after.prevImage)
    }

    @Test
    fun theSamePictureTwiceIsNotASecondRepair() {
        twoRowsSharingOneStep()
        val corrected = picture(File(context.cacheDir, "same-twice.png"), 1)
        assertTrue(EventRows.acceptCandidate(context, "rowA", "step-a", corrected, "acc1"))
        val once = StepLibrary.all(context).single()
        assertEquals("the first repair did not land", 1, once.rev)

        // The card said the repair failed, so he pressed again with the same picture.
        assertTrue(EventStore.repairSharedStep(context, once.id, corrected))

        val twice = StepLibrary.all(context).single()
        assertEquals("a second press with the same picture bumped the rev", 1, twice.rev)
        assertEquals("and it replaced the picture again", once.image, twice.image)
        assertFalse(
            "another picture was copied into the library folder",
            File(context.filesDir, "steps/${once.id}-r2.png").exists()
        )
    }
}
