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
import com.fishbot.record.PressVerdict
import com.fishbot.record.RunLedger
import com.fishbot.record.Seen
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.record.pressVerdict
import com.fishbot.safety.TapGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A control he taught while it was moving is never pressed on one frame, however clearly it scores.
 *
 * The events list is a column of row pictures and a fling moves a row several hundred pixels between two
 * frames, so 0.97 on a control that has already slid away is confidently wrong. The teach already
 * measured how still the thing was - the runner just never read it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FragileStepTest {

    private companion object {
        const val GAME = "com.game.underwater"
        const val CLEAR = 0.97
    }

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private var taps = 0
    private var centreX = 200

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
        centreX = 200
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

    private fun runner(stable: Float) = FlowRunner(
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
                    timeoutMs = 20_000L, fallback = StepFallback.STOP, stable = stable
                )
            )
        ),
        onDirectFinished = {},
        loadTemplate = { Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888) },
        log = {},
        find = { _, _, _, _ ->
            Match(x = centreX, y = 200, width = 40, height = 40, score = CLEAR, runnerUp = 0.2)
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
    fun aControlMovingTwentyPixelsBetweenFramesIsNotPressed() {
        // The screen is 540 wide, so the settle distance is 10 pixels: 20 is a control that has moved,
        // not the same control photographed twice. The step was taught moving, so it is on the two-look
        // path and the movement is what decides.
        val run = runner(stable = 0.1f)
        run.onFrame(screen, 1_000L, tapCounter(), {})
        centreX = 220
        run.onFrame(screen, 1_300L, tapCounter(), {})

        assertEquals("a control that slid away is not pressed on either look", 0, taps)
    }

    @Test
    fun aControlThatStaysPutIsPressedOnTheSecondLook() {
        val run = runner(stable = 0.1f)
        run.onFrame(screen, 1_000L, tapCounter(), {})
        run.onFrame(screen, 1_300L, tapCounter(), {})

        assertEquals("the same place twice is the same control", 1, taps)
    }

    @Test
    fun aStillTaughtStepKeepsTheFastPath() {
        // The other half of the rule: a step he taught on a still control is not slowed down by any of
        // this. One clear look, one press.
        val run = runner(stable = 0.9f)
        run.onFrame(screen, 1_000L, tapCounter(), {})

        assertEquals("a still-taught step presses on its first frame", 1, taps)
        assertTrue(
            "and nothing was held",
            ledgerLines().none {
                it.contains(RunLedger.HELD_MOVING) || it.contains(RunLedger.HELD_UNSETTLED)
            }
        )
    }

    @Test
    fun aStepTaughtWhileMovingWaitsEvenForAClearScore() {
        // He taught this one while the thing was sliding, so the picture is not trusted on one frame
        // even at 0.97 - which is the whole point: the score says the picture matched, and says nothing
        // about whether the control is still there.
        val run = runner(stable = 0.1f)
        run.onFrame(screen, 1_000L, tapCounter(), {})
        assertEquals("nothing pressed on the first frame", 0, taps)
        assertTrue(
            "and the wait is the moving one, not the marginal one",
            ledgerLines().any { it.contains(RunLedger.HELD_MOVING) }
        )
        assertTrue(
            "a held look is never a miss",
            ledgerLines().none { it.contains("outcome=timeout") || it.contains("outcome=miss") }
        )

        run.onFrame(screen, 1_300L, tapCounter(), {})
        assertEquals("two looks that agree, and then it presses", 1, taps)
    }

    @Test
    fun theRuleItselfKeepsTheTwoKindsOfWaitApart() {
        val threshold = MatchThreshold.STEP
        val settle = MatchThreshold.settlePx(540)
        val first = Seen(CLEAR, 200, 200, 3, 1_000L)

        assertEquals(
            "a clear score on a still-taught step presses at once",
            PressVerdict.PRESS,
            pressVerdict(first, null, threshold, settle, 0, taughtFragile = false)
        )
        assertEquals(
            "the same score on a step taught moving does not",
            PressVerdict.HOLD_MOVING,
            pressVerdict(first, null, threshold, settle, 0, taughtFragile = true)
        )
        assertEquals(
            "and a weak score is the other kind of wait",
            PressVerdict.HOLD_UNSETTLED,
            pressVerdict(Seen(0.88, 200, 200, 3, 1_000L), null, threshold, settle, 0, taughtFragile = false)
        )
        assertEquals(
            "an agreeing look presses, fragile or not",
            PressVerdict.PRESS,
            pressVerdict(first, Seen(CLEAR, 201, 201, 3, 700L), threshold, settle, 1, taughtFragile = true)
        )
    }

    @Test
    fun aTaughtStepCarriesItsStillness() {
        // The parser is the only thing that was missing: every writer already stored it.
        assertEquals(
            "a step taught on a still control",
            0.9f,
            FlowStep(id = "s", image = null, action = StepAction.TAP, timeoutMs = 1000L,
                fallback = StepFallback.STOP, stable = 0.9f).stable,
            0.0001f
        )
    }
}
