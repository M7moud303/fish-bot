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
import com.fishbot.record.PopupGate
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.record.StopWhy
import com.fishbot.safety.TapGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A run that has nothing to do ends, and a run with work stops between events, never inside one.
 *
 * Both directions of the same guessed constant. An empty screen used to rescan for the whole ten-minute
 * ceiling and then stop with the hard-ceiling sentence, which is advice for a mistake he did not make; and
 * a busy queue reached the same ceiling mid-step, leaving a stage half-played that the game then holds.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RunBudgetTest {

    private companion object {
        const val GAME = "com.game.underwater"
        const val CLEAR = 0.97
    }

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private var taps = 0

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        screen = Bitmap.createBitmap(540, 960, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        TapGate.stopReason = ""
        AutoRecord.setGamePackage(context, GAME)
        ForegroundApp.set(AutoRecord.gamePackage(context).ifEmpty { GAME })
        PopupGate.reset()
        TreeSnapshot.clear()
        taps = 0
    }

    private fun event(id: String) = FlowEvent(
        id = id, name = id, entry = "/tmp/t.png",
        steps = listOf(
            FlowStep(
                id = "$id-0", image = "/tmp/t.png", action = StepAction.FINISHED,
                timeoutMs = 5_000L, fallback = StepFallback.STOP
            )
        )
    )

    private fun runner(events: List<FlowEvent>, found: Boolean) = FlowRunner(
        context = context,
        flow = Flow(events),
        state = FlowState(context),
        monitorOnly = false,
        accountConfirmed = true,
        onlyEventId = null,
        onDirectFinished = {},
        loadTemplate = { Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888) },
        log = {},
        find = { _, _, _, _ ->
            if (!found) null
            else Match(x = 100, y = 100, width = 40, height = 40, score = CLEAR, runnerUp = 0.2)
        }
    )

    private fun tapCounter(): (Float, Float) -> Boolean = { _, _ ->
        taps++
        true
    }

    @Test
    fun anEmptyScreenEndsTheRunInsteadOfBurningTheCeiling() {
        // One event, nothing matching it: the run discovers, finds nothing, and waits. It used to wait out
        // the ten-minute ceiling; it must end at the idle limit, and it must not say the ceiling's words.
        val run = runner(listOf(event("row-x")), found = false)
        run.onFrame(screen, 1_000L, tapCounter(), {}, frameAtMs = 1_000L)
        run.onFrame(screen, 91_500L, tapCounter(), {}, frameAtMs = 91_500L)

        assertTrue(
            "the run says there was nothing on the screen",
            run.status.contains(StopWhy.NOTHING_ON_SCREEN.line())
        )
        assertFalse(
            "and it does not blame the run's length",
            run.status.contains(StopWhy.RUN_TOO_LONG.line())
        )
        assertEquals("nothing was pressed on an empty screen", 0, taps)
    }

    @Test
    fun theIdleLimitIsNotSpentBeforeItIsDue() {
        // The same run a minute in: still waiting, not stopped. An idle exit that fires early would end
        // runs that were only between two events.
        val run = runner(listOf(event("row-x")), found = false)
        run.onFrame(screen, 1_000L, tapCounter(), {}, frameAtMs = 1_000L)
        run.onFrame(screen, 60_000L, tapCounter(), {}, frameAtMs = 60_000L)

        assertFalse(
            "a minute of waiting is not ninety seconds of waiting",
            run.status.contains(StopWhy.NOTHING_ON_SCREEN.line())
        )
    }

    @Test
    fun aBusyQueueStopsAtAnEventBoundaryNotMidStep() {
        // Two events, both on screen. Both play, and the budget is only checked when the second one ends -
        // so the stop lands between two events, which is the rule: a stage left half-played holds the game.
        val run = runner(listOf(event("row-a"), event("row-b")), found = true)
        run.onFrame(screen, 1_000L, tapCounter(), {}, frameAtMs = 1_000L)
        // Two events: two minutes plus ninety seconds each is five minutes. The second frame is past it,
        // and it lands after row-b's own step has finished.
        run.onFrame(screen, 400_000L, tapCounter(), {}, frameAtMs = 400_000L)

        assertTrue(
            "the budget is what ended it",
            run.status.contains(StopWhy.RUN_BUDGET_DONE.line())
        )
        assertFalse(
            "not the hard ceiling",
            run.status.contains(StopWhy.RUN_TOO_LONG.line())
        )
        assertTrue("and no step was left as a timeout", !run.status.contains("الخطوة مش ظهرت"))
    }
}
