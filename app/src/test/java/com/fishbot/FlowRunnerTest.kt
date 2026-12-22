package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A direct run plays one taught sequence and nothing else, and a step that cannot be matched with
 * confidence ends the run and says which step it was. Neither ever taps on a guess.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class FlowRunnerTest {

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private lateinit var template: Bitmap

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        screen = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        template = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
    }

    private fun event(id: String, steps: Int): FlowEvent {
        val list = (0 until steps).map { i ->
            FlowStep(
                id = "step-$i",
                image = "/tmp/template.png",
                action = if (i == steps - 1) StepAction.FINISHED else StepAction.TAP,
                timeoutMs = 1000L,
                fallback = StepFallback.RETRY
            )
        }
        return FlowEvent(id = id, name = "مسار", entry = "/tmp/template.png", steps = list)
    }

    private fun runner(
        event: FlowEvent,
        found: Boolean,
        taps: MutableList<Pair<Float, Float>>,
        finished: MutableList<String>
    ) = FlowRunner(
        context = context,
        flow = Flow(emptyList()),
        state = FlowState(context),
        monitorOnly = false,
        accountConfirmed = true,
        onlyEventId = null,
        directEvent = event,
        onDirectFinished = { finished.add(event.id) },
        loadTemplate = { template },
        log = {},
        find = { _, _, _ -> if (found) Match(10, 10, 40, 40, 0.95) else null }
    )

    @Test
    fun aDirectRunPlaysItsStepsAndFinishesOnce() {
        val taps = ArrayList<Pair<Float, Float>>()
        val finished = ArrayList<String>()
        val run = runner(event("path-raid", 3), found = true, taps = taps, finished = finished)
        var now = 1_000_000L
        repeat(14) {
            now += 1_000
            run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})
        }
        assertFalse(run.isAborted)
        assertTrue("a tap for each step", taps.size >= 2)
        assertEquals(listOf("path-raid"), finished)
    }

    @Test
    fun aRowThatNeverWentDarkRedStopsTheRunBeforeTheNextStep() {
        // The tapped row is still on screen in its old look: it never got selected, so pressing
        // متابعة would open the wrong event. The run must stop instead.
        val steps = (0 until 3).map { i ->
            FlowStep(
                id = "step-$i",
                image = "/tmp/t$i.png",
                action = if (i == 2) StepAction.FINISHED else StepAction.TAP,
                timeoutMs = 1000L,
                fallback = StepFallback.RETRY
            )
        }
        val event = FlowEvent(
            id = "rowpath:underwater-spear",
            name = "المسار",
            entry = "/tmp/t0.png",
            steps = steps,
            confirmGoneAfter = 1
        )
        val taps = ArrayList<Pair<Float, Float>>()
        val run = FlowRunner(
            context = context,
            flow = Flow(emptyList()),
            state = FlowState(context),
            monitorOnly = false,
            accountConfirmed = true,
            onlyEventId = null,
            directEvent = event,
            onDirectFinished = {},
            loadTemplate = { Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888) },
            log = {},
            find = { _, _, _ -> Match(10, 10, 40, 40, 0.95) }
        )
        var now = 1_000_000L
        repeat(14) {
            now += 1_000
            run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})
        }
        assertTrue(run.isAborted)
        assertTrue(run.status.contains("الصف مش متحدد"))
        // The two taps before it happened; متابعة never did.
        assertTrue(taps.size <= 2)
    }

    @Test
    fun aStepThatNeverMatchesStopsTheRunAndSaysWhichOne() {
        val taps = ArrayList<Pair<Float, Float>>()
        val finished = ArrayList<String>()
        val run = runner(event("path-arena", 2), found = false, taps = taps, finished = finished)
        var now = 1_000_000L
        repeat(40) {
            now += 1_000
            run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})
        }
        assertTrue(run.isAborted)
        assertTrue("never taps on a guess", taps.isEmpty())
        assertTrue(finished.isEmpty())
        assertTrue(run.status.contains("step-0"))
    }
}
