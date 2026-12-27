package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.EventRecorder
import com.fishbot.record.StepFallback
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.GameProfiles
import com.fishbot.store.SharedStore
import com.fishbot.store.StepLibrary
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * A step's learning belongs to the control it was measured on, not to the slot it happened to sit
 * in.
 *
 * A re-teach is the repair he reaches for when the sequence changed, and nothing about that repair
 * inserts, deletes or reorders anything: he records the event again and the steps come back in
 * whatever order the game now presents. Carrying a step's record and fallback by slot hands the
 * control that now sits in slot 3 the scores, attempts and bar of the control that used to be
 * there, so a bar as low as the adaptive floor can end up on a button it was never measured on.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StepControlKeyTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
    }

    /**
     * A picture with a band across it: [seed] sets how much of it is black, so every seed here is a
     * different control and no fixture can pass for another one.
     */
    private fun picture(seed: Int): Bitmap {
        val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint()
        p.color = Color.WHITE
        c.drawRect(0f, 0f, 64f, 64f, p)
        p.color = Color.BLACK
        c.drawRect(0f, 0f, 64f, 8f * seed, p)
        return b
    }

    private fun taught(vararg crops: Bitmap): Boolean = EventRows.saveSteps(
        context,
        ROW,
        "",
        EventRows.KIND_PATH,
        crops.map { EventRecorder.Step("step", it, 1) }
    )

    private fun stepIds(): List<String> = EventRows.get(context, ROW)!!.path.map { it.id }

    @Test
    fun aControlThatMovedKeepsItsOwnLearningAndTheOneThatTookItsSlotDoesNot() {
        val a = picture(1)
        val b = picture(2)
        val c = picture(3)
        // The fixtures have to be three different controls, or this test proves nothing at all.
        assertNotEquals("two fixtures hash the same, so the test cannot tell them apart", StepLibrary.hash(a), StepLibrary.hash(b))
        assertNotEquals("two fixtures hash the same, so the test cannot tell them apart", StepLibrary.hash(b), StepLibrary.hash(c))
        assertTrue("the first teach was not saved", taught(a, b, c))

        val middle = stepIds()[1]
        assertTrue(
            "the record of the middle step was not written",
            EventRows.recordStepAttempt(context, ROW, EventRows.KIND_PATH, middle, 0.93, true, true)
        )
        assertTrue(
            "the fallback of the middle step was not written",
            EventRows.setStepFallback(context, ROW, EventRows.KIND_PATH, middle, StepFallback.STOP)
        )

        // He records the same three controls again, with the middle one last. Nothing was inserted,
        // deleted or reskinned - the sequence changed.
        assertTrue("the second teach was not saved", taught(c, a, b))
        val after = EventRows.get(context, ROW)!!.path

        val moved = EventRows.stepRecord(context, ROW, EventRows.KIND_PATH, after[2].id)
        assertNotNull("the control that moved to the end lost its record", moved)
        assertEquals("the control that moved kept the wrong number of attempts", 1, moved!!.attempts)
        assertEquals("the control that moved kept the wrong best score", 0.93, moved.bestScore, 0.0001)
        assertEquals(
            "the control that moved lost the fallback he set on it",
            StepFallback.STOP,
            after[2].fallback
        )
        assertNull(
            "the control that took the middle slot inherited the record of the one that left it",
            EventRows.stepRecord(context, ROW, EventRows.KIND_PATH, after[1].id)
        )
        assertEquals(
            "the control that took the middle slot inherited the fallback of the one that left it",
            StepFallback.RETRY,
            after[1].fallback
        )
    }

    @Test
    fun anInsertedStepBringsNothingWithItAndTheStepItPushedDownKeepsItsOwn() {
        val a = picture(1)
        val b = picture(2)
        val inserted = picture(5)
        assertTrue("the first teach was not saved", taught(a, b))

        val second = stepIds()[1]
        assertTrue(
            "the record of the second step was not written",
            EventRows.recordStepAttempt(context, ROW, EventRows.KIND_PATH, second, 0.71, false, false)
        )
        assertTrue(
            "the fallback of the second step was not written",
            EventRows.setStepFallback(context, ROW, EventRows.KIND_PATH, second, StepFallback.STOP)
        )

        // He records the same two controls with one more between them.
        assertTrue("the second teach was not saved", taught(a, inserted, b))
        val after = EventRows.get(context, ROW)!!.path

        assertNull(
            "a newly taught control inherited the record of the step it pushed down",
            EventRows.stepRecord(context, ROW, EventRows.KIND_PATH, after[1].id)
        )
        assertEquals(
            "a newly taught control inherited the fallback of the step it pushed down",
            StepFallback.RETRY,
            after[1].fallback
        )
        val pushed = EventRows.stepRecord(context, ROW, EventRows.KIND_PATH, after[2].id)
        assertNotNull("the control the insert pushed down lost its own record", pushed)
        assertEquals("the pushed-down control kept the wrong number of attempts", 1, pushed!!.attempts)
        assertEquals(
            "the pushed-down control lost the fallback he set on it",
            StepFallback.STOP,
            after[2].fallback
        )
    }

    @Test
    fun aControlTaughtOnANewPictureStartsCleanInsteadOfInheritingTheOldBar() {
        val a = picture(1)
        val b = picture(2)
        val reskin = picture(5)
        assertNotEquals(
            "the reskin fixture hashes the same as the original, so it is not a new picture",
            StepLibrary.hash(a),
            StepLibrary.hash(reskin)
        )
        assertTrue("the first teach was not saved", taught(a, b))

        val first = stepIds()[0]
        assertTrue(
            "the record of the first step was not written",
            EventRows.recordStepAttempt(context, ROW, EventRows.KIND_PATH, first, 0.88, true, true)
        )
        assertTrue(
            "the fallback of the first step was not written",
            EventRows.setStepFallback(context, ROW, EventRows.KIND_PATH, first, StepFallback.STOP)
        )

        // The first control is drawn differently now, so he records it again on the new picture.
        assertTrue("the second teach was not saved", taught(reskin, b))
        val after = EventRows.get(context, ROW)!!.path

        assertNull(
            "a control taught on a new picture inherited the old picture's record",
            EventRows.stepRecord(context, ROW, EventRows.KIND_PATH, after[0].id)
        )
        assertEquals(
            "a control taught on a new picture inherited the old picture's fallback",
            StepFallback.RETRY,
            after[0].fallback
        )
        assertNull(
            "the control that did not change picked up a record that is not its own",
            EventRows.stepRecord(context, ROW, EventRows.KIND_PATH, after[1].id)
        )
    }

    @Test
    fun everyTaughtStepRecordsTheControlItPresses() {
        assertTrue("the teach was not saved", taught(picture(1), picture(2)))
        val shared = File(SharedStore.windowDir(context), "$ROW.json")
        val file = if (shared.isFile) shared else File(File(AccountStore.dir(context), "window"), "$ROW.json")
        assertTrue("the row was not written where the store reads it ($file)", file.isFile)
        val steps = JSONObject(file.readText()).optJSONArray(EventRows.KIND_PATH)
        assertNotNull("the row holds no path steps after a teach", steps)
        assertEquals("the row does not hold the two steps that were taught", 2, steps!!.length())
        for (i in 0 until steps.length()) {
            val key = steps.optJSONObject(i)?.optString("control").orEmpty()
            assertTrue(
                "step $i was written with no control key, so a re-teach can only match it by slot",
                key.isNotBlank()
            )
        }
    }

    private companion object {
        const val ROW = "arena"
    }
}
