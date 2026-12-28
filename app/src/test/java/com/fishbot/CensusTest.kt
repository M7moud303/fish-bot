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
import com.fishbot.record.StopWhy
import com.fishbot.safety.TapGate
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A screen the app does not know is not a step that broke.
 *
 * The run only ever asked "is my step here". These two cases are the whole point of the census: an unknown screen
 * stops as an unknown screen and blames nothing, and a known screen with a missing step still stops as a step and
 * still blames the row - the classification has to cut both ways or it is just a new message.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class CensusTest {

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private lateinit var first: Bitmap
    private lateinit var second: Bitmap

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        screen = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        first = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        second = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        FlowState(context).resetToday()
    }

    private fun event() = FlowEvent(
        id = "rowpath:underwater-spear",
        name = "الصيد",
        entry = "/tmp/e.png",
        steps = listOf(
            FlowStep("step-0", "/tmp/a.png", StepAction.TAP, 1_000L, StepFallback.STOP),
            FlowStep("step-1", "/tmp/b.png", StepAction.TAP, 1_000L, StepFallback.STOP),
            FlowStep("step-2", "/tmp/b.png", StepAction.FINISHED, 1_000L, StepFallback.STOP)
        )
    )

    /**
     * [elsewhere] is the score the OTHER known picture gets on this frame: high means the screen is the app's own
     * and this step is simply missing, zero means nothing the app knows is on it at all.
     */
    private fun runner(elsewhere: Double, asked: MutableList<String>): FlowRunner {
        val templates = mapOf("/tmp/a.png" to first, "/tmp/b.png" to second)
        return FlowRunner(
            context = context,
            flow = Flow(emptyList()),
            state = FlowState(context),
            monitorOnly = false,
            accountConfirmed = true,
            onlyEventId = null,
            directEvent = event(),
            loadTemplate = { path -> asked.add(path); templates[path] },
            log = {},
            find = { _, template, _, threshold ->
                // The step being looked for never matches; the other picture matches when the caller says the
                // screen is the app's own, and only above the census floor.
                if (template === first) {
                    null
                } else if (elsewhere >= threshold) {
                    Match(10, 10, 40, 40, elsewhere, -1.0, templateScale = 1f)
                } else {
                    null
                }
            }
        )
    }

    private fun drive(run: FlowRunner) {
        var now = 1_000_000L
        repeat(20) {
            now += 100
            run.onFrame(screen, now, { _, _ -> true }, {})
        }
    }

    @Test
    fun aScreenWithNoneOfTheAppsOwnPicturesStopsAsAnUnknownScreen() {
        val asked = ArrayList<String>()
        val run = runner(elsewhere = 0.0, asked = asked)
        drive(run)
        assertTrue("the run stops", run.isAborted)
        assertTrue(
            "and it stops as an unknown screen, not as a broken step: ${run.status}",
            run.status.contains(StopWhy.UNKNOWN_SCREEN.cause)
        )
    }

    @Test
    fun aKnownScreenWithAMissingStepStillBlamesTheRow() {
        // The other picture is on the screen at 0.70: this is the app's own screen, and the step is missing.
        val asked = ArrayList<String>()
        val run = runner(elsewhere = 0.70, asked = asked)
        drive(run)
        assertTrue("the run stops", run.isAborted)
        assertTrue(
            "and it stops as a step, not as an unknown screen: ${run.status}",
            !run.status.contains(StopWhy.UNKNOWN_SCREEN.cause)
        )
        assertTrue(
            "the row is the one blamed: ${run.status}",
            run.status.contains(StopWhy.STEP_TIMEOUT.cause) || run.status.contains(StopWhy.STEP_SLOW.cause)
        )
    }
}
