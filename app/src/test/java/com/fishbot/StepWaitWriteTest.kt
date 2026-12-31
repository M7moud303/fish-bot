package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.GameProfiles
import com.fishbot.record.EventRecorder
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The learned wait is one field on one step, written without touching anything else.
 *
 * The repair pass is the only place it is stored: the row is being written anyway, and a step the repair did
 * not touch keeps its picture, its id and its history while its wait catches up with what its hits measured.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StepWaitWriteTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
    }

    private fun taughtRow(id: String): List<String> {
        EventRows.rename(context, id, "الصيد")
        val steps = (0 until 2).map { i ->
            EventRecorder.Step("step-$i", Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888), 1)
        }
        assertTrue(EventRows.saveSteps(context, id, "", EventRows.KIND_PATH, steps))
        return EventRows.get(context, id)!!.path.map { it.id }
    }

    @Test
    fun theLearnedWaitIsStoredOnTheStepAndNothingElseChanges() {
        val rowId = "underwater-spear"
        val ids = taughtRow(rowId)
        val before = EventRows.get(context, rowId)!!.path.first { it.id == ids[0] }
        assertEquals("a taught step starts on his own number", 0L, before.waitMs)

        assertTrue(
            EventRows.setStepWait(context, rowId, EventRows.KIND_PATH, ids[0], 16_000L, tapBase = true)
        )

        val after = EventRows.get(context, rowId)!!.path.first { it.id == ids[0] }
        assertEquals(16_000L, after.waitMs)
        // And which base that number is on. A number written without it reads as one from before the base moved,
        // and the rebase pass then adds the recorded pause to it a second time.
        assertEquals("tap", after.waitBase)
        assertEquals(
            "a step this write did not touch carries no base",
            "",
            EventRows.get(context, rowId)!!.path.first { it.id == ids[1] }.waitBase
        )
        assertEquals("the picture is untouched", before.image, after.image)
        assertEquals("and the timeout he taught", before.timeoutMs, after.timeoutMs)
        assertEquals(
            "the other step learned nothing",
            0L,
            EventRows.get(context, rowId)!!.path.first { it.id == ids[1] }.waitMs
        )
    }

    @Test
    fun clearingTheWaitPutsTheStepBackOnWhatHeTaught() {
        val rowId = "underwater-spear"
        val ids = taughtRow(rowId)
        assertTrue(
            EventRows.setStepWait(context, rowId, EventRows.KIND_PATH, ids[0], 16_000L, tapBase = true)
        )
        assertTrue(
            EventRows.setStepWait(context, rowId, EventRows.KIND_PATH, ids[0], 0L, tapBase = true)
        )
        assertEquals(0L, EventRows.get(context, rowId)!!.path.first { it.id == ids[0] }.waitMs)
    }

    @Test
    fun aStepThatIsNotInTheRowIsNotWritten() {
        val rowId = "underwater-spear"
        taughtRow(rowId)
        assertFalse(
            EventRows.setStepWait(context, rowId, EventRows.KIND_PATH, "no-such-step", 16_000L, tapBase = true)
        )
    }
}
