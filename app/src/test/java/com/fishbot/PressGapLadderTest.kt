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
 * A press that changed nothing buys the game more time, not the same rhythm again.
 *
 * The screen never changes in these tests, so every press after the first is a dead one. The run has to
 * be seen waiting two seconds, then four, before it presses - and then stopping on the third dead press,
 * as it always did.
 *
 * This is also the test that pins down what "a dead press" means: the press before is judged once, when
 * its rung has passed, not on every frame in between. Judged per frame, three frames of a screen that
 * had not redrawn yet stopped a run about a second after a press that had worked.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PressGapLadderTest {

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
        screen = patterned()
        TapGate.runActive = true
        TapGate.monitorOnly = false
        TapGate.stopReason = ""
        TapGate.clearGuardForTest()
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

    /** Four identical steps, so one press moves to the next step and the dead presses keep counting. */
    private fun runner(repeat: Boolean = false) = FlowRunner(
        context = context,
        flow = Flow(emptyList()),
        state = FlowState(context),
        monitorOnly = false,
        accountConfirmed = true,
        onlyEventId = null,
        directEvent = FlowEvent(
            id = "row-x", name = "مسار", entry = "/tmp/t.png",
            steps = (0 until 4).map { n ->
                FlowStep(
                    id = "step-$n", image = "/tmp/t.png", action = StepAction.TAP,
                    timeoutMs = 60_000L, fallback = StepFallback.STOP, repeat = repeat
                )
            }
        ),
        onDirectFinished = {},
        loadTemplate = { Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888) },
        log = {},
        // The ledger line is written by the caller, as it is in the app; without this the fixture
        // asserts a line nothing can write.
        onAttempt = TestGlobals.ledgerOnAttempt(context),
        find = { _, _, _, _ ->
            Match(x = 20, y = 20, width = 40, height = 40, score = CLEAR, runnerUp = 0.2)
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
    fun aOneShotStepWaitsAndNeverPressesAgain() {
        val run = runner()
        run.onFrame(screen, 1_000L, tapCounter(), {})
        assertEquals("the first press goes out at once", 1, taps)

        // 340ms later: the gate's own 700ms floor refuses, and the press before is judged - it changed
        // nothing, so the step gets the wait instead of a second press.
        run.onFrame(screen, 1_340L, tapCounter(), {})
        assertEquals("the gate's floor holds", 1, taps)

        run.onFrame(screen, 1_700L, tapCounter(), {})
        assertEquals("inside the wait", 1, taps)
        assertTrue(
            "and the wait is written with the rung it is giving the screen",
            ledgerLines().any { it.contains("held:dead-gap:2000") }
        )

        run.onFrame(screen, 3_100L, tapCounter(), {})
        assertEquals("the screen has not answered, and no second press leaves", 1, taps)

        // The wait is used up and the screen still has not changed: the run stops, and the reason blames
        // neither the event nor the step.
        run.onFrame(screen, 3_800L, tapCounter(), {})
        assertEquals("still one press", 1, taps)
        assertEquals(StopWhy.SCREEN_NEVER_ANSWERED.line(), TapGate.stopReason)
        assertFalse("and the event is not blamed for it", StopWhy.SCREEN_NEVER_ANSWERED.blamesTheEvent)
    }

    @Test
    fun aRepeatStepDoesNotClimb() {
        val run = runner(repeat = true)
        run.onFrame(screen, 1_000L, tapCounter(), {})
        assertEquals("the first press", 1, taps)

        // A sweep or a tap-again control keeps its short gap: 250ms is deliberate, and a ladder on it
        // would turn a sweep into a crawl.
        run.onFrame(screen, 1_400L, tapCounter(), {})
        assertEquals("400ms is enough for a repeat step", 2, taps)
        assertTrue(
            "and no rung was written for it",
            ledgerLines().none { it.contains("held:dead-gap") }
        )
    }
}
