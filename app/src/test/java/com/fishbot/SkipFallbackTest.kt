package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.capture.ForegroundApp
import com.fishbot.capture.TreeSnapshot
import com.fishbot.record.AutoRecord
import com.fishbot.record.Flow
import com.fishbot.record.FlowEvent
import com.fishbot.record.FlowRunner
import com.fishbot.record.FlowState
import com.fishbot.record.FlowStep
import com.fishbot.record.Match
import com.fishbot.record.MatchThreshold
import com.fishbot.record.PopupGate
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.record.StopWhy
import com.fishbot.safety.TapGate
import com.fishbot.store.EventStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A step allowed to be missing is passed over; a step that must be there still stops the run.
 *
 * SKIP and STOP were one instruction: an optional step that is legitimately absent ended the run and benched the row
 * after three tries, with a reason that blamed the event. The shipped fishing profile's own start step carries
 * "fallback": "skip", so this fired on the ordinary path.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class SkipFallbackTest {

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private lateinit var first: Bitmap
    private lateinit var absent: Bitmap
    private lateinit var third: Bitmap

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        screen = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        first = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        absent = Bitmap.createBitmap(41, 41, Bitmap.Config.ARGB_8888)
        third = Bitmap.createBitmap(42, 42, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        TapGate.stopReason = ""
        TapGate.lastTapRefusal = ""
        PopupGate.reset()
        TreeSnapshot.clear()
        ForegroundApp.clearForTest()
        FlowState(context).resetToday()
        AutoRecord.setGamePackage(context, "com.thegame.fishing")
    }

    private fun event(middle: StepFallback) = FlowEvent(
        id = "rowpath:skip", name = "الصيد", entry = "/tmp/s1.png",
        steps = listOf(
            FlowStep("s1", "/tmp/s1.png", StepAction.TAP, 1_000L, StepFallback.STOP),
            FlowStep("s2", "/tmp/s2.png", StepAction.TAP, 1_000L, middle),
            FlowStep("s3", "/tmp/s3.png", StepAction.TAP, 1_000L, StepFallback.STOP)
        )
    )

    private fun run(middle: StepFallback, taps: MutableList<Pair<Float, Float>>, outcomes: MutableList<String>): FlowRunner {
        val runner = FlowRunner(
            context = context,
            flow = Flow(emptyList()),
            state = FlowState(context),
            monitorOnly = false,
            accountConfirmed = true,
            onlyEventId = null,
            directEvent = event(middle),
            loadTemplate = { path ->
                when (path) {
                    "/tmp/s1.png" -> first
                    "/tmp/s3.png" -> third
                    else -> absent
                }
            },
            log = {},
            // The middle step's picture is nowhere on this frame; the other two are.
            find = { _, template, _, _ ->
                if (template === absent) null else Match(10, 10, 40, 40, 0.95, -1.0, templateScale = 1f)
            },
            onAttempt = { _, _, _, _, _, _, outcome, _, _, _ -> outcomes.add(outcome) }
        )
        var now = 1_000_000L
        repeat(80) {
            now += 200
            runner.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})
        }
        return runner
    }

    @Test
    fun anOptionalStepIsPassedOverAndTheRunGoesOn() {
        val taps = ArrayList<Pair<Float, Float>>()
        val outcomes = ArrayList<String>()
        val runner = run(StepFallback.SKIP, taps, outcomes)
        assertFalse("the run was not aborted: ${runner.status}", runner.isAborted)
        assertEquals("the two steps that are there were pressed", 2, taps.size)
        assertTrue("and the absence was written as its own word: $outcomes", outcomes.contains("absent"))
        assertFalse("not as a miss: $outcomes", outcomes.contains("skipped"))
        assertEquals("the row is not benched", 0, EventStore.consecutiveFailures(context, "rowpath:skip"))
    }

    @Test
    fun aStepThatMustBeThereStillStopsTheRun() {
        val taps = ArrayList<Pair<Float, Float>>()
        val outcomes = ArrayList<String>()
        val runner = run(StepFallback.STOP, taps, outcomes)
        assertTrue("it stops: ${runner.status}", runner.isAborted)
        assertTrue(
            "with the reason that says the step did not appear: ${runner.status}",
            runner.status.contains(StopWhy.STEP_TIMEOUT.cause)
        )
        assertEquals("and it counts against the row", 1, EventStore.consecutiveFailures(context, "rowpath:skip"))
    }

    @Test
    fun theFirstStepNeverSkipsWhateverTheRowSays() {
        // The first step's picture is the event's identity check, and it is the one place a skip turns "not here"
        // into a wrong action: walked past, the run enters an event that is not on screen and starts pressing inside
        // whatever is there. So a row that says skip on its first step still stops, in the same words a row that
        // never allowed a skip uses. This case used to assert the opposite - a skip plus one sentence - and the
        // sentence is gone with the behaviour.
        val lines = ArrayList<String>()
        val runner = FlowRunner(
            context = context,
            flow = Flow(emptyList()),
            state = FlowState(context),
            monitorOnly = false,
            accountConfirmed = true,
            onlyEventId = null,
            directEvent = FlowEvent(
                id = "rowpath:first", name = "الصيد", entry = "/tmp/s2.png",
                steps = listOf(
                    FlowStep("s2", "/tmp/s2.png", StepAction.TAP, 1_000L, StepFallback.SKIP),
                    FlowStep("s3", "/tmp/s3.png", StepAction.TAP, 1_000L, StepFallback.STOP)
                )
            ),
            loadTemplate = { path -> if (path == "/tmp/s3.png") third else absent },
            log = { line -> lines.add(line) },
            find = { _, template, _, _ -> if (template === absent) null else Match(10, 10, 40, 40, 0.95, -1.0, templateScale = 1f) }
        )
        var now = 1_000_000L
        repeat(40) {
            now += 200
            runner.onFrame(screen, now, { _, _ -> true }, {})
        }
        assertTrue(
            "it stops as a step that did not appear: ${runner.status}",
            runner.status.contains(StopWhy.STEP_TIMEOUT.cause)
        )
        assertFalse(
            "and nothing was walked past: $lines",
            lines.any { it.contains("مش هيتأكد إنه الحدث الصح") }
        )
    }

    @Test
    fun anAbsenceIsNotAMissInTheHistoryEither() {
        // The word the runner writes for an optional step must not raise that step's bar or count as drift.
        val line = com.fishbot.record.RunLedger.line(
            at = 1L, event = "rowpath:skip", step = "s2", attempt = 1, match = null,
            threshold = MatchThreshold.STEP, waitedMs = 1_000L, outcome = "absent"
        )
        val attempt = com.fishbot.learn.AttemptHistory.parse(line)!!
        assertFalse(attempt.missed)
    }
}
