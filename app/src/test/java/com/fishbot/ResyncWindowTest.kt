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
import com.fishbot.safety.TapGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A run that comes back reads the screen before it presses on it.
 *
 * The pause keeps the step's clock, which is right - but the run does not know what screen the call
 * left the game on, and the first frame after a resume is often the screen still drawing itself. A
 * press on that frame is how a phone call becomes a wrong tap.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ResyncWindowTest {

    private companion object {
        const val GAME = "com.game.underwater"
        const val OTHER = "com.android.dialer"
        const val CLEAR = 0.97
    }

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private var taps = 0
    private var found = false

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
        found = false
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

    private fun runner() = FlowRunner(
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
                    timeoutMs = 5_000L, fallback = StepFallback.STOP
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
            if (found) Match(x = 20, y = 20, width = 40, height = 40, score = CLEAR, runnerUp = 0.2)
            else null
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
    fun theFirstFramesAfterACallAreReadAndNotPressed() {
        val run = runner()
        run.onFrame(screen, 1_000L, tapCounter(), {})
        assertEquals("nothing to press yet", 0, taps)

        // A call takes the screen, and the game comes back to a screen that is still drawing.
        ForegroundApp.set(OTHER)
        run.onFrame(screen, 1_500L, tapCounter(), {})
        assertTrue("waiting", run.isSuspended)

        found = true
        ForegroundApp.set(GAME)
        run.onFrame(screen, 2_000L, tapCounter(), {})
        assertEquals("the frame the game came back on is read, not pressed", 0, taps)
        assertTrue(
            "and the wait is written as a settle, never as a miss",
            ledgerLines().any { it.contains(RunLedger.HELD_RESYNC) }
        )

        run.onFrame(screen, 2_300L, tapCounter(), {})
        assertEquals("still inside the window", 0, taps)

        // Past the window the screen has been read twice and nothing moved: press.
        run.onFrame(screen, 2_700L, tapCounter(), {})
        assertEquals("the press happens once the screen is known", 1, taps)
    }

    @Test
    fun aRunThatNeverLeftPressesOnItsFirstFrame() {
        found = true
        val run = runner()
        run.onFrame(screen, 1_000L, tapCounter(), {})

        assertEquals("no window without a resume: the fast path is untouched", 1, taps)
        assertTrue(
            "and nothing was held",
            ledgerLines().none { it.contains(RunLedger.HELD_RESYNC) }
        )
    }
}
