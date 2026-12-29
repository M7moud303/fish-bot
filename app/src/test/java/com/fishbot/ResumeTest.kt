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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A run that was cut off resumes at the step it stopped on, and a fresh event still starts at zero.
 *
 * The day used to hold one word per event - pending, done, skipped - with the step index living only in the
 * runner, so an interruption left the game on a stage screen and the next run scanned for entry pictures that
 * were not there. The picture is still the arbiter: if the resumed step is not on the screen, nothing is pressed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ResumeTest {

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private lateinit var template: Bitmap

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        screen = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        template = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        FlowState(context).resetToday()
    }

    private fun threeSteps() = FlowEvent(
        id = "rowpath:underwater-spear",
        name = "الصيد",
        entry = "/tmp/e.png",
        steps = (0 until 3).map { i ->
            FlowStep(
                id = "step-$i",
                image = "/tmp/s$i.png",
                action = if (i == 2) StepAction.FINISHED else StepAction.TAP,
                timeoutMs = 1_000L,
                fallback = StepFallback.RETRY
            )
        }
    )

    private fun runner(
        state: FlowState,
        asked: MutableList<String>,
        event: FlowEvent = threeSteps()
    ) = FlowRunner(
        context = context,
        flow = Flow(emptyList()),
        state = state,
        monitorOnly = false,
        accountConfirmed = true,
        onlyEventId = null,
        directEvent = event,
        loadTemplate = { path -> asked.add(path); template },
        log = {},
        find = { _, _, _, _ -> Match(10, 10, 40, 40, 0.95) }
    )

    private fun frames(run: FlowRunner, taps: MutableList<Pair<Float, Float>>, count: Int) {
        var now = 1_000_000L
        repeat(count) {
            now += 1_000
            run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})
        }
    }

    @Test
    fun aSecondRunLooksFirstAtTheStepTheFirstRunStoppedOn() {
        val state = FlowState(context)
        val event = threeSteps()
        val firstAsked = ArrayList<String>()
        val firstTaps = ArrayList<Pair<Float, Float>>()
        frames(runner(state, firstAsked, event), firstTaps, 3)

        val at = state.inProgressStep(event.id)
        assertNotNull("the day knows the event was cut off mid-way", at)
        assertTrue("and knows which step", at!! >= 1)

        // A second runner over the same FlowState, as a restart or a second run would be.
        val secondAsked = ArrayList<String>()
        val secondTaps = ArrayList<Pair<Float, Float>>()
        frames(runner(state, secondAsked, event), secondTaps, 1)
        assertEquals(
            "the first look of the resumed run is the step it stopped on, not the entry",
            event.steps[at].image,
            secondAsked.first()
        )
    }

    @Test
    fun aFreshEventStillStartsAtItsFirstStep() {
        val state = FlowState(context)
        val event = threeSteps()
        val asked = ArrayList<String>()
        val taps = ArrayList<Pair<Float, Float>>()
        frames(runner(state, asked, event), taps, 1)
        assertEquals(event.steps[0].image, asked.first())
        assertEquals("and the day says it is on its first step", 0, state.inProgressStep(event.id))
    }

    @Test
    fun clearingAPointerDoesNotClaimTheRunStoppedOnItsFirstStep() {
        // The queue drops the pointer of every row it offers, because the entry picture being on screen is
        // the evidence that nothing started. Written as «in-progress:0» that clear reuses the day's word for
        // a run that began and is on its first step - and the cut-off line reads any pointer as «mid-stage,
        // open the game and continue», so a row that never began was described as one that stopped half way.
        val state = FlowState(context)
        val event = threeSteps()
        state.markInProgress(event.id, 3)
        assertEquals(3, state.inProgressStep(event.id))

        state.clearInProgress(event.id)

        assertEquals(
            "a cleared pointer still reads as a run that started",
            FlowState.PENDING,
            state.status(event.id)
        )
        assertNull("the cleared row still has a step to resume at", state.inProgressStep(event.id))
    }

    @Test
    fun clearingAPointerLeavesTheDaysOwnAnswerAlone() {
        val state = FlowState(context)
        val event = threeSteps()
        state.mark(event.id, FlowState.DONE)

        state.clearInProgress(event.id)

        assertEquals(
            "clearing a pointer took the day's answer with it",
            FlowState.DONE,
            state.status(event.id)
        )
    }

    @Test
    fun aFinishedEventIsDoneAndNotInProgress() {
        val state = FlowState(context)
        val event = threeSteps()
        val asked = ArrayList<String>()
        val taps = ArrayList<Pair<Float, Float>>()
        frames(runner(state, asked, event), taps, 12)
        assertEquals(FlowState.DONE, state.status(event.id))
        assertNull("a finished event has no step to resume at", state.inProgressStep(event.id))
    }
}
