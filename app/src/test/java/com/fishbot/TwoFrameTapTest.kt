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
import com.fishbot.record.MatchThreshold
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
 * A marginal match waits for a second look before the finger moves.
 *
 * The matcher is injected, so "one frame at 0.88" and "two frames at 0.88" are exact, and the ledger is
 * read back so a wait is proven to be written as a wait and not as a miss.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TwoFrameTapTest {

    private companion object {
        const val GAME = "com.game.underwater"
        const val MARGINAL = 0.88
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

    private fun runner(score: Double, hit: () -> Boolean): FlowRunner = FlowRunner(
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
                    threshold = MatchThreshold.STEP, timeoutMs = 5_000L, fallback = StepFallback.STOP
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
            if (hit()) Match(x = 20, y = 20, width = 40, height = 40, score = score, runnerUp = 0.2)
            else null
        }
    )

    private fun tapCounter(): (Float, Float) -> Boolean = { _, _ ->
        taps++
        true
    }

    private fun ledgerLines(): List<String> {
        // The ledger writes on its own thread: wait for the queue to drain, then read.
        var spins = 0
        while (RunLedger.pending() > 0 && spins++ < 200) Thread.sleep(5)
        return RunLedger.read(context, 200)
    }

    @Test
    fun oneMarginalFrameDoesNotPress() {
        val run = runner(MARGINAL) { true }
        run.onFrame(screen, 1_000L, tapCounter(), {})

        assertEquals("one frame at 0.88 is not evidence enough to press", 0, taps)
        assertTrue(
            "and the wait is written as a wait, never as a miss",
            ledgerLines().any { it.contains(RunLedger.HELD_UNSETTLED) }
        )
        assertTrue(
            "nothing was recorded as a timeout while the run was waiting",
            ledgerLines().none { it.contains("outcome=timeout") }
        )
    }

    @Test
    fun twoMarginalFramesPressOnce() {
        val run = runner(MARGINAL) { true }
        run.onFrame(screen, 1_000L, tapCounter(), {})
        assertEquals("still waiting after one look", 0, taps)

        run.onFrame(screen, 1_300L, tapCounter(), {})
        assertEquals("two agreeing looks, one press", 1, taps)
    }

    @Test
    fun aClearMatchPressesOnTheFirstFrame() {
        val run = runner(CLEAR) { true }
        run.onFrame(screen, 1_000L, tapCounter(), {})

        assertEquals("0.97 against 0.86 presses at once: the fast path keeps its timing", 1, taps)
        assertTrue(
            "and nothing was held",
            ledgerLines().none { it.contains(RunLedger.HELD_UNSETTLED) }
        )
    }

    @Test
    fun aLookThatFindsNothingResetsTheWait() {
        var found = true
        val run = runner(MARGINAL) { found }
        run.onFrame(screen, 1_000L, tapCounter(), {})
        assertEquals("held", 0, taps)

        // The picture is gone for one look: the agreement is broken, so the next marginal look starts
        // the wait over instead of pressing on the strength of a look that agreed with nothing.
        found = false
        run.onFrame(screen, 1_300L, tapCounter(), {})
        found = true
        run.onFrame(screen, 1_600L, tapCounter(), {})

        assertEquals("the wait started over rather than pressing on a broken streak", 0, taps)
    }
}
