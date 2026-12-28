package com.fishbot

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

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
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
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
        find = { _, _, _, _ -> if (found) Match(10, 10, 40, 40, 0.95) else null }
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
            find = { _, _, _, _ -> Match(10, 10, 40, 40, 0.95) }
        )
        var now = 1_000_000L
        repeat(14) {
            now += 1_000
            run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})
        }
        assertTrue(run.isAborted)
        assertTrue(run.status.contains("الحدث مش اتحدد"))
        assertTrue(run.status.contains("—"))
        // The two taps before it happened; متابعة never did.
        assertTrue(taps.size <= 2)
    }

    /**
     * A draft step - one saved without a picture - is walked past, said out loud and counted.
     *
     * It used to be walked past in silence: the run reported a clean play over a step he never finished
     * teaching. It is not a stop, because a draft is his gap to fix in ten seconds and a stop would bench
     * a row for something that is not the event's fault - and a benched row cannot earn the success that
     * clears it.
     */
    @Test
    fun aDraftStepInTheMiddleIsWalkedPastAndCounted() {
        val steps = listOf(
            FlowStep("step-0", "/tmp/t0.png", StepAction.TAP, 1000L, StepFallback.RETRY),
            FlowStep("step-1", null, StepAction.TAP, 1000L, StepFallback.RETRY),
            FlowStep("step-2", "/tmp/t2.png", StepAction.FINISHED, 1000L, StepFallback.RETRY)
        )
        val event = FlowEvent(id = "path-draft", name = "المسار", entry = "/tmp/t0.png", steps = steps)
        val taps = ArrayList<Pair<Float, Float>>()
        val run = runner(event, found = true, taps = taps, finished = ArrayList())
        var now = 1_000_000L
        repeat(20) {
            now += 1_000
            run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})
        }
        assertFalse("a draft in the middle is not a stop", run.isAborted)
        assertEquals("the two taught steps were pressed and the draft was not", 2, taps.size)
        assertEquals("and the run counted what it walked past", 1, run.skippedSteps)
    }

    /**
     * A draft entry step stops the run before it presses anything.
     *
     * The entry step is how a row recognises its own event. Without it the run would be playing an event
     * the app never recognised, so this one is not a step to walk past - it is a row that cannot start.
     */
    @Test
    fun aDraftEntryStepStopsBeforePressingAnything() {
        val steps = listOf(
            FlowStep("step-0", null, StepAction.TAP, 1000L, StepFallback.RETRY),
            FlowStep("step-1", "/tmp/t1.png", StepAction.FINISHED, 1000L, StepFallback.RETRY)
        )
        val event = FlowEvent(id = "path-draft-entry", name = "المسار", entry = "/tmp/t0.png", steps = steps)
        val taps = ArrayList<Pair<Float, Float>>()
        val run = runner(event, found = true, taps = taps, finished = ArrayList())
        var now = 1_000_000L
        repeat(10) {
            now += 1_000
            run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})
        }
        assertTrue("the row cannot start", run.isAborted)
        assertEquals("and nothing was pressed", 0, taps.size)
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
        // The stop is a line he can act on: what happened, then what to do. It used to name the
        // step's internal id, which told him nothing he could use.
        assertTrue(run.status.contains("الخطوة مش اتطابقت"))
        assertTrue("the line carries a next action", run.status.contains("—"))
        assertFalse("no internal id may leak", run.status.contains("step-"))
    }

    @Test
    fun theLastStepHavingNoPictureStopsTheRunInsteadOfHanging() {
        // A sequence whose last step was taught without a picture: advanceStep has exits that do
        // not move the index, so the loop that skips picture-less steps handed the same step back
        // for ever and onFrame never returned. The bot froze mid-run and nothing threw.
        val list = listOf(
            FlowStep(
                id = "step-0", image = "/tmp/template.png", action = StepAction.TAP,
                timeoutMs = 1000L, fallback = StepFallback.RETRY
            ),
            FlowStep(
                id = "step-1", image = "", action = StepAction.TAP,
                timeoutMs = 1000L, fallback = StepFallback.RETRY
            )
        )
        val e = FlowEvent(id = "path-raid", name = "مسار", entry = "/tmp/template.png", steps = list)
        val taps = ArrayList<Pair<Float, Float>>()
        val finished = ArrayList<String>()
        val run = runner(e, found = true, taps = taps, finished = finished)

        var now = 1_000_000L
        repeat(20) {
            now += 1_000
            run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})
        }

        // The proof it came back is that onFrame returned at all: the frozen version never did.
        // The last step may not be walked past: a step with no picture cannot be verified, and a run
        // that walks past it "finishes" an event whose last action never ran. So this is a stop now,
        // with its own sentence, and the no-hang property is what stays: onFrame returned and the run
        // ended instead of handing the same step back for ever.
        assertTrue("and it stopped instead of hanging", run.isAborted)
    }

    @Test
    fun aLeadingPicturelessStepIsWalkedPastAndTheRowRuns() {
        // The recorder keeps a press that came before the first frame with no picture on purpose, and
        // forcedPathEvent takes the entry as the step that carries the picture. That press was never
        // matchable and never pressed, so walking past it skips nothing - refusing it stopped every
        // row whose path begins with one.
        val list = listOf(
            FlowStep(
                id = "step-0", image = "", action = StepAction.TAP,
                timeoutMs = 1000L, fallback = StepFallback.STOP
            ),
            FlowStep(
                id = "step-1", image = "/tmp/template.png", action = StepAction.TAP,
                timeoutMs = 1000L, fallback = StepFallback.STOP
            )
        )
        val e = FlowEvent(id = "path-raid", name = "مسار", entry = "/tmp/template.png", steps = list)
        val taps = ArrayList<Pair<Float, Float>>()
        val finished = ArrayList<String>()
        val run = runner(e, found = true, taps = taps, finished = finished)

        var now = 1_000_000L
        repeat(20) {
            now += 1_000
            run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})
        }

        assertTrue("the run ended", finished.isNotEmpty())
        assertFalse("and a leading picture-less step is not a failure", run.isAborted)
    }

    @Test
    fun aPicturelessStepAfterAPicturedOneStopsTheRun() {
        // In the middle it is a skip the run did not make: the step it replaces had a picture, so the
        // path is broken there and claiming progress would be a claim nobody verified.
        val list = listOf(
            FlowStep(
                id = "step-0", image = "/tmp/template.png", action = StepAction.TAP,
                timeoutMs = 1000L, fallback = StepFallback.STOP
            ),
            FlowStep(
                id = "step-1", image = "", action = StepAction.TAP,
                timeoutMs = 1000L, fallback = StepFallback.STOP
            ),
            FlowStep(
                id = "step-2", image = "/tmp/template.png", action = StepAction.TAP,
                timeoutMs = 1000L, fallback = StepFallback.STOP
            )
        )
        val e = FlowEvent(id = "path-raid", name = "مسار", entry = "/tmp/template.png", steps = list)
        val taps = ArrayList<Pair<Float, Float>>()
        val finished = ArrayList<String>()
        val run = runner(e, found = true, taps = taps, finished = finished)

        var now = 1_000_000L
        repeat(20) {
            now += 1_000
            run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})
        }

        assertTrue("the run stopped instead of skipping a step it had a picture for", run.isAborted)
        assertEquals(StopWhy.STEP_NO_PICTURE.line(), TapGate.stopReason)
    }

    @Test
    fun thePopupBudgetIsThisRunsNotTheProcesses() {
        // Twenty dismissals in the life of the app used to exhaust the budget for every later run:
        // a popup then could not be closed, no step matched, and the row was blamed for it.
        repeat(30) { PopupGate.landed(1_000L + it) }
        assertFalse("spent before the run", PopupGate.canDismiss())

        runner(event("path-raid", 2), found = true, taps = ArrayList(), finished = ArrayList())

        assertTrue("a new run starts with its own budget", PopupGate.canDismiss())
    }

    @Test
    fun anUnconfirmedAccountStopsTheRun() {
        val finished = ArrayList<String>()
        val run = FlowRunner(
            context = context,
            flow = Flow(emptyList()),
            state = FlowState(context),
            monitorOnly = false,
            accountConfirmed = false,
            onlyEventId = null,
            directEvent = event("path-raid", 2),
            onDirectFinished = { finished.add("done") },
            loadTemplate = { template },
            log = {},
            find = { _, _, _, _ -> Match(10, 10, 40, 40, 0.95) }
        )

        var now = 1_000_000L
        repeat(5) {
            now += 1_000
            run.onFrame(screen, now, { _, _ -> true }, {})
        }

        assertTrue("it stops instead of repeating every frame", run.isAborted)
        assertTrue(run.status.contains("الحساب مش متأكد"))
        assertTrue("and it says what to do", run.status.contains("—"))
        assertTrue("nothing was pressed on an unconfirmed account", finished.isEmpty())
    }

    @Test
    fun aBenchedEventIsNotOfferedOnItsOwn() {
        val e = event("path-raid", 2)
        java.io.File(AccountStore.eventsDir(context), "path-raid.json").let {
            it.parentFile?.mkdirs()
            it.writeJsonAtomic(
                org.json.JSONObject().put("id", "path-raid").put("state", "ok")
                    .put("stats", org.json.JSONObject().put("streak", EventStore.FAILS_TO_BENCH)).toString()
            )
        }
        val logs = ArrayList<String>()
        val run = FlowRunner(
            context = context,
            flow = Flow(listOf(e)),
            state = FlowState(context),
            monitorOnly = false,
            accountConfirmed = true,
            onlyEventId = null,
            loadTemplate = { template },
            log = { logs.add(it) },
            find = { _, _, _, _ -> Match(10, 10, 40, 40, 0.95) }
        )
        run.onFrame(screen, 1_000_000L, { _, _ -> true }, {})
        assertFalse("a benched row is skipped, not acted on", run.isAborted)
        assertTrue("the skip is said out loud: $logs", logs.any { it.contains("موقوف") && it.contains("مسار") })
    }
}
