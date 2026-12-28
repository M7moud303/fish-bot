package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.Flow
import com.fishbot.record.FlowEvent
import com.fishbot.record.FlowRunner
import com.fishbot.record.FlowState
import com.fishbot.record.FlowStep
import com.fishbot.record.Match
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.safety.TapGate
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A good run teaches every step it took, including the last one.
 *
 * The step that ends an event never passes through advanceStep - the FINISHED action, and the last step
 * of a direct run - so it used to be the one step of every successful run that learned nothing. And
 * because advanceStep and the ending both want to write, the guard has to make it exactly once: a step
 * recorded twice for one visit would learn twice from one round.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FinishWritesRecordTest {

    private companion object {
        const val ROW = "finish-test-row"
    }

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private lateinit var picture: Bitmap

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        screen = patterned()
        picture = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        TapGate.stopReason = ""
    }

    private fun patterned(w: Int = 540, h: Int = 1200): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val row = IntArray(w)
        for (y in 0 until h) {
            java.util.Arrays.fill(row, if (y < h / 2) 0xFF102030.toInt() else 0xFFE8C050.toInt())
            bmp.setPixels(row, 0, w, 0, y, w, 1)
        }
        return bmp
    }

    /** An event whose single step ends it: the path that never reaches advanceStep. */
    private fun runner(finished: MutableList<Unit>, action: StepAction = StepAction.FINISHED) = FlowRunner(
        context = context,
        flow = Flow(emptyList()),
        state = FlowState(context),
        monitorOnly = false,
        accountConfirmed = true,
        onlyEventId = null,
        directEvent = FlowEvent(
            id = "rowpath:$ROW", name = "مسار", entry = "one.png",
            steps = listOf(
                FlowStep(id = "last-step", image = "one.png", action = action,
                    timeoutMs = 1000L, fallback = StepFallback.STOP)
            )
        ),
        onDirectFinished = { finished.add(Unit) },
        loadTemplate = { picture },
        log = {},
        find = { _, _, _, _ ->
            Match(x = 20, y = 20, width = 40, height = 40, score = 0.93, runnerUp = 0.2)
        }
    )

    @Test
    fun theStepThatEndsTheRunIsWrittenExactlyOnce() {
        val before = EventRows.stepRecord(context, ROW, "path", "last-step", AccountStore.active(context))
        val finished = ArrayList<Unit>()
        val run = runner(finished)
        run.onFrame(screen, android.os.SystemClock.elapsedRealtime() + 60_000L, { _, _ -> true }, {})

        assertEquals("the run ended on its FINISHED step", 1, finished.size)
        val after = EventRows.stepRecord(context, ROW, "path", "last-step", AccountStore.active(context))
        assertNotNull("the last step of a good run is recorded", after)
        assertEquals(
            "and recorded once, not twice",
            (before?.attempts ?: 0) + 1,
            after!!.attempts
        )
        assertEquals("with its hit", (before?.hits ?: 0) + 1, after.hits)
        assertEquals("and the score it was found at", 0.93, after.bestScore, 0.02)
    }

    @Test
    fun aTapOutcomeWritesNothingExtra() {
        // The outcome after a press - "tap-changed-where-tapped" and the rest - is about the screen
        // after the tap, not about finding the step. Counting it would count every working step twice,
        // which is why the visit is written by the runner once and never from an attempt callback.
        val before = EventRows.stepRecord(context, ROW, "path", "last-step", AccountStore.active(context))
        val finished = ArrayList<Unit>()
        val run = runner(finished, action = StepAction.TAP)
        run.onFrame(screen, android.os.SystemClock.elapsedRealtime() + 60_000L, { _, _ -> true }, {})

        val after = EventRows.stepRecord(context, ROW, "path", "last-step", AccountStore.active(context))
        assertNotNull("the step is recorded", after)
        assertEquals(
            "one visit, one attempt: the press did not add a second",
            (before?.attempts ?: 0) + 1,
            after!!.attempts
        )
    }
}
