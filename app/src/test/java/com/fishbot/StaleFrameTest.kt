package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.capture.ForegroundApp
import com.fishbot.record.AutoRecord
import com.fishbot.record.Flow
import com.fishbot.record.FlowEvent
import com.fishbot.record.FlowRunner
import com.fishbot.record.FlowState
import com.fishbot.record.FlowStep
import com.fishbot.record.Match
import com.fishbot.record.RunLedger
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
 * A press on an old frame lands where the control used to be, and the step gets blamed for it.
 *
 * The frame is taken, then searched, then pressed on. On a cool phone that is 30 to 80ms; on a hot one
 * the search alone is 200 to 400ms, so the picture in hand can be a third of a second old. The press
 * used to leave anyway - and when it missed, the timeout blamed the event, benched a row that was
 * working, and sent him to re-teach a step that was fine. The frame's age is now carried from the capture
 * into the runner: an old frame is not pressed on, and a timeout that never got a fair look says the
 * phone is slow instead of blaming the step.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StaleFrameTest {

    private companion object {
        const val GAME = "com.game.underwater"
        const val CLEAR = 0.97
        const val FRESH = 50L
    }

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private var taps = 0

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        screen = patterned()
        TapGate.runActive = true
        TapGate.monitorOnly = false
        TapGate.stopReason = ""
        AutoRecord.setGamePackage(context, GAME)
        ForegroundApp.set(AutoRecord.gamePackage(context).ifEmpty { GAME })
        RunLedger.file(context).delete()
        taps = 0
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

    private fun runner(
        timeoutMs: Long = 20_000L,
        found: Boolean = true
    ) = FlowRunner(
        context = context,
        flow = Flow(emptyList()),
        state = FlowState(context),
        monitorOnly = false,
        accountConfirmed = true,
        onlyEventId = null,
        directEvent = FlowEvent(
            id = "row-x", name = "مسار", entry = "/tmp/t.png",
            steps = listOf(
                FlowStep(
                    id = "step-0", image = "/tmp/t.png", action = StepAction.TAP,
                    timeoutMs = timeoutMs, fallback = StepFallback.STOP
                )
            )
        ),
        onDirectFinished = {},
        loadTemplate = { Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888) },
        log = {},
        // The ledger line is written by the caller, as it is in the app; without this the fixture
        // asserts a line nothing can write.
        onAttempt = TestGlobals.ledgerOnAttempt(context),
        find = { _, _, _, _ ->
            if (!found) null
            else Match(x = 200, y = 200, width = 40, height = 40, score = CLEAR, runnerUp = 0.2)
        }
    )

    private fun tapCounter(): (Float, Float) -> Boolean = { _, _ ->
        taps++
        true
    }

    private fun ledgerLines(): List<String> {
        var spins = 0
        while (RunLedger.pending() > 0 && spins++ < 200) Thread.sleep(5)
        return RunLedger.read(context, 200)
    }

    @Test
    fun aFrameOlderThanTheBudgetIsNotPressedOn() {
        // 800ms old against a 250ms budget: the search would have spent the time between the picture and
        // the touch, so the picture is not evidence of where the control is now.
        val run = runner()
        run.onFrame(screen, 1_000L, tapCounter(), {}, frameAtMs = 200L)

        assertEquals("an old frame is never pressed on", 0, taps)
        assertTrue(
            "and the status says it is waiting for a new frame, not failing",
            run.status.contains("الفريم قديم")
        )
        assertFalse(
            "nothing was blamed on the step",
            run.status.contains(StopWhy.STEP_TIMEOUT.line())
        )
    }

    @Test
    fun theNextFrameGetsThePress() {
        // The skip is not a lost turn: the frame after it is fresh and presses at once.
        val run = runner()
        run.onFrame(screen, 1_000L, tapCounter(), {}, frameAtMs = 200L)
        run.onFrame(screen, 1_100L, tapCounter(), {}, frameAtMs = 1_050L)

        assertEquals("a fresh frame presses", 1, taps)
    }

    @Test
    fun thePressIsWrittenWithItsFrameAge() {
        // The number he can look at afterwards: how old the picture was when the touch left.
        val run = runner()
        run.onFrame(screen, 1_100L, tapCounter(), {}, frameAtMs = 1_050L)

        assertEquals("the press happened", 1, taps)
        val line = ledgerLines().firstOrNull { it.contains("press=age") }
        assertTrue("the press carries its frame age", line != null)
        assertTrue("and the age is the measured one", line!!.contains("frameAge=$FRESH"))
        assertTrue("with the step it was for", line.contains("step=step-0"))
    }

    @Test
    fun aTimeoutWithTooFewLooksStopsOnThePhoneNotTheStep() {
        // Two looks in half a second on a step that never matched: the step was not given a fair look, so
        // this is the app not keeping up - not a step that has stopped working.
        val run = runner(timeoutMs = 500L, found = false)
        run.onFrame(screen, 1_000L, tapCounter(), {}, frameAtMs = 1_000L)
        run.onFrame(screen, 1_600L, tapCounter(), {}, frameAtMs = 1_600L)

        assertTrue(
            "the stop says the app is not keeping up",
            run.status.contains(StopWhy.SLOW_DEVICE.line())
        )
        assertFalse(
            "and it does not blame the step",
            run.status.contains(StopWhy.STEP_TIMEOUT.line())
        )
        assertFalse(
            "no timeout was recorded against the step",
            ledgerLines().any { it.contains("outcome=timeout") }
        )
    }

    @Test
    fun theSameTimeoutWithEnoughLooksStillBlamesTheStep() {
        // The other half of the rule: five looks at a steady rate is a step that is genuinely not there,
        // and that stop must stay exactly what it was.
        val run = runner(timeoutMs = 500L, found = false)
        for (at in longArrayOf(1_000L, 1_150L, 1_300L, 1_450L, 1_600L)) {
            run.onFrame(screen, at, tapCounter(), {}, frameAtMs = at)
        }

        assertTrue(
            "a step that was looked at properly is still blamed",
            run.status.contains(StopWhy.STEP_TIMEOUT.line())
        )
        assertFalse(
            "and the phone is not blamed for it",
            run.status.contains(StopWhy.SLOW_DEVICE.line())
        )
    }
}
