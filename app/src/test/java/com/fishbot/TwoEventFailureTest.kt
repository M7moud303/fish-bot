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
import com.fishbot.store.EventStore
import com.fishbot.safety.TapGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * One event failing a step does not throw away the events queued behind it.
 *
 * The retry unit used to be the whole run: an unexpected screen at step 3 of the first event aborted,
 * the gate closed, and the capture service stopped - so the other events he queued were lost with it.
 * The queue can hold every event whose entry picture is on screen, and the per-event watchdogs are
 * already reset per event, so the run carries on to the next one. Two events failing in a row is the
 * screen rather than the events, and that stops the run.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TwoEventFailureTest {

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private lateinit var aEntry: Bitmap
    private lateinit var aStep: Bitmap
    private lateinit var bEntry: Bitmap
    private lateinit var bStep: Bitmap

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        screen = patterned()
        aEntry = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        aStep = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        bEntry = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        bStep = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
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

    private fun event(id: String, entry: String, step: String) = FlowEvent(
        id = id,
        name = id,
        entry = entry,
        steps = listOf(
            FlowStep(id = "$id-step", image = step, action = StepAction.TAP,
                timeoutMs = 500L, fallback = StepFallback.STOP)
        )
    )

    private fun runner(
        taps: MutableList<Pair<Float, Float>>,
        stepsOnScreen: Set<String>
    ) = FlowRunner(
        context = context,
        flow = Flow(
            listOf(
                event("A", "a-entry.png", "a-step.png"),
                event("B", "b-entry.png", "b-step.png")
            )
        ),
        state = FlowState(context),
        monitorOnly = false,
        accountConfirmed = true,
        onlyEventId = null,
        directEvent = null,
        onDirectFinished = {},
        loadTemplate = { path ->
            when (path) {
                "a-entry.png" -> aEntry
                "a-step.png" -> aStep
                "b-entry.png" -> bEntry
                else -> bStep
            }
        },
        log = {},
        find = { _, template, _, _ ->
            val hit = (template === aEntry) ||
                (template === bEntry) ||
                (template === aStep && "a-step.png" in stepsOnScreen) ||
                (template === bStep && "b-step.png" in stepsOnScreen)
            if (hit) Match(x = 20, y = 20, width = 40, height = 40, score = 0.99, runnerUp = 0.2) else null
        }
    )

    private fun tap(taps: MutableList<Pair<Float, Float>>): (Float, Float) -> Boolean =
        { x, y -> taps.add(x to y); true }

    @Test
    fun oneEventFailingDoesNotEndTheRun() {
        val taps = ArrayList<Pair<Float, Float>>()
        // Both entry pictures are on the screen; only B's step picture is.
        val run = runner(taps, stepsOnScreen = setOf("b-step.png"))
        val now = android.os.SystemClock.elapsedRealtime() + 60_000L
        run.onFrame(screen, now, tap(taps), {})            // the scan picks up A and B, A starts
        run.onFrame(screen, now + 700L, tap(taps), {})     // A's step times out: A fails
        run.onFrame(screen, now + 900L, tap(taps), {})     // a fresh scan, B starts
        run.onFrame(screen, now + 1_100L, tap(taps), {})   // B's step is there

        assertEquals("the run did not stop", "", TapGate.stopReason)
        assertTrue("the event behind it was played", taps.isNotEmpty())
        assertEquals("and A was counted once", 1, EventStore.consecutiveFailures(context, "A"))
    }

    @Test
    fun twoEventsFailingInARowStopsTheRun() {
        val taps = ArrayList<Pair<Float, Float>>()
        // Neither event's step is on the screen: this is the screen being wrong, not one event.
        val run = runner(taps, stepsOnScreen = emptySet())
        val now = android.os.SystemClock.elapsedRealtime() + 60_000L
        run.onFrame(screen, now, tap(taps), {})
        run.onFrame(screen, now + 700L, tap(taps), {})     // A fails
        run.onFrame(screen, now + 900L, tap(taps), {})     // a fresh scan, B starts
        run.onFrame(screen, now + 1_600L, tap(taps), {})   // B fails: that is two

        assertTrue("two in a row is the screen, and the run stops", TapGate.stopReason.isNotEmpty())
        assertTrue("and nothing was pressed", taps.isEmpty())
    }
}
