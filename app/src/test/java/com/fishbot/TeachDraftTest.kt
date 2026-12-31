package com.fishbot

import android.content.Context
import com.fishbot.record.AutoRecord
import com.fishbot.record.EventRecorder
import com.fishbot.store.EventRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The draft a stop leaves behind.
 *
 * This is the one path whose failure costs him five minutes of work: he presses stop, the crops are
 * still being cut on a worker, and the app dies. The draft is written before that worker starts and
 * is read back on the next launch. These tests are the proof that it comes back - the same taps, the
 * same row, no pictures - and that a real save clears it, so the two cannot both be true.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TeachDraftTest {

    private val ctx: Context = RuntimeEnvironment.getApplication()

    private fun taps(): List<EventRecorder.Tap> = listOf(
        EventRecorder.Tap(1_000L, 120f, 340f),
        EventRecorder.Tap(2_000L, 500f, 700f),
        EventRecorder.Tap(3_000L, 260f, 980f)
    )

    private fun target() = AutoRecord.RecordTarget(
        isRow = true, id = "row-draft", side = EventRows.KIND_PATH, name = "حدث تجريبي"
    )

    @Test
    fun aDraftComesBackAsStepsWithTheirTapsAndNoPictures() {
        AutoRecord.discardDraft(ctx)
        AutoRecord.writeDraft(ctx, target(), taps())
        assertTrue("the draft is on disk the moment the stop happens", AutoRecord.draftFile(ctx).isFile)

        // A fresh reader, the way a restart would read it.
        val recovered = AutoRecord.recoverDraft(ctx)

        assertEquals("every tap comes back [" + com.fishbot.record.AutoRecord.lastDraftNote + "]", 3, recovered)
        val row = EventRows.get(ctx, "row-draft")
        assertNotNull("the row it belonged to is the row it is saved to", row)
        val steps = row!!.path
        assertEquals(3, steps.size)
        assertEquals(120f, steps[0].pressX, 0.5f)
        assertEquals(340f, steps[0].pressY, 0.5f)
        assertEquals(500f, steps[1].pressX, 0.5f)
        assertEquals(980f, steps[2].pressY, 0.5f)
        assertTrue("a recovered step has no picture", steps.all { it.image.isNullOrBlank() })
        assertFalse("and the draft is gone once it has been taken", AutoRecord.draftFile(ctx).isFile)
    }

    @Test
    fun aRowThatAlreadyHasStepsIsNotOverwritten() {
        AutoRecord.discardDraft(ctx)
        // A row that can already be run.
        AutoRecord.writeDraft(ctx, target(), taps())
        assertEquals(3, AutoRecord.recoverDraft(ctx))
        val before = EventRows.get(ctx, "row-draft")!!.path

        // A second session's draft, from a run that died.
        AutoRecord.writeDraft(ctx, target(), listOf(EventRecorder.Tap(9_000L, 1f, 2f)))
        val recovered = AutoRecord.recoverDraft(ctx)

        assertEquals("nothing is taken from a row that already has steps", 0, recovered)
        val after = EventRows.get(ctx, "row-draft")!!.path
        assertEquals("the taught path is untouched", before.size, after.size)
        assertEquals(before[0].pressX, after[0].pressX, 0.5f)
        // Decided once, not left waiting: a draft that cannot be saved used to stay under its own name, so every
        // launch re-logged it - and if the row later emptied, the next open wrote this old teach into it as
        // pictureless steps. It is kept, renamed, so the taps are still there for a diagnostic and nothing reads
        // them again.
        assertFalse("the draft is out of the recovery path's way", AutoRecord.draftFile(ctx).isFile)
        val refused = java.io.File(AutoRecord.draftFile(ctx).parentFile, "teach-draft.refused.json")
        assertTrue("and kept, renamed, rather than thrown away", refused.isFile)
        assertTrue("and the second open takes nothing either", AutoRecord.recoverDraft(ctx) == 0)
        refused.delete()
    }

    @Test
    fun aFinishedSaveLeavesNoDraft() {
        AutoRecord.discardDraft(ctx)
        AutoRecord.writeDraft(ctx, target(), taps())
        assertTrue(AutoRecord.draftFile(ctx).isFile)

        AutoRecord.discardDraft(ctx)

        assertFalse("a saved teach leaves nothing behind", AutoRecord.draftFile(ctx).isFile)
        assertEquals("and a second read finds nothing to recover", 0, AutoRecord.recoverDraft(ctx))
    }
}
