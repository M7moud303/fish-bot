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
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A stage the app could not see close is not a clean success.
 *
 * closeStage always ended in finishEvent, and finishEvent credited any event that pressed something - so the one
 * verdict that means "I could not tell whether the stage closed" marked the event done, cleared its bench streak
 * and told him it was finished. Worse than the old stop, which at least said it did not know.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StageCreditTest {

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private lateinit var entry: Bitmap
    private lateinit var control: Bitmap

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        screen = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        entry = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        control = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        FlowState(context).resetToday()
    }

    private fun stage() = FlowEvent(
        id = "rowpath:stage",
        name = "مرحلة",
        entry = "/tmp/e.png",
        steps = listOf(
            FlowStep("step-0", "/tmp/s0.png", StepAction.TAP, 1_000L, StepFallback.STOP),
            FlowStep("step-1", "/tmp/s1.png", StepAction.TAP, 1_000L, StepFallback.STOP)
        ),
        mustFinish = true
    )

    @Test
    fun aStageThatNeverClosedIsNotMarkedDone() {
        val state = FlowState(context)
        val templates = mapOf("/tmp/e.png" to entry, "/tmp/s0.png" to control, "/tmp/s1.png" to control)
        val run = FlowRunner(
            context = context,
            flow = Flow(emptyList()),
            state = state,
            monitorOnly = false,
            accountConfirmed = true,
            onlyEventId = null,
            directEvent = stage(),
            loadTemplate = { path -> templates[path] },
            log = {},
            // The control is found and pressed; the entry picture never comes back afterwards, and the control
            // never moves, so the stage's fate stays unknown.
            find = { _, template, _, _ ->
                if (template === control) Match(10, 10, 40, 40, 0.95, -1.0, templateScale = 1f) else null
            }
        )
        var now = 1_000_000L
        repeat(40) {
            now += 1_000
            run.onFrame(screen, now, { _, _ -> true }, {})
        }
        assertNotEquals("an unclosed stage is not a finished event", FlowState.DONE, state.status("rowpath:stage"))
        // Unconfirmed, not skipped: the runner stopped writing SKIPPED when the two were split - skipped is a
        // decision the bot made, and this is a state of knowledge. This test still expected the old word, so it
        // was asserting against the tree it was written for rather than the one it runs on.
        assertEquals(
            "it is written as unconfirmed, which is what «I could not tell» is worth",
            FlowState.UNCONFIRMED,
            state.status("rowpath:stage")
        )
    }
}
