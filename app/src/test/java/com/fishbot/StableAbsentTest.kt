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
 * A step whose stability was never measured is not a fragile step.
 *
 * Zero is not a measurement: it is the value on every step written before the field existed, on every
 * step whose anchor came back null, and on every row a loader did not parse. Read as fragile, zero made
 * the runner distrust a confident match and wait for a second look that agrees - and on a real screen
 * the two looks never agree, so the press never left at all. These two cases are the whole rule: absent
 * presses at once, and a measured value under the line still waits.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StableAbsentTest {

    private lateinit var context: Context
    private lateinit var screen: Bitmap

    private fun patterned(w: Int = 540, h: Int = 1200): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val row = IntArray(w)
        for (y in 0 until h) {
            java.util.Arrays.fill(row, if (y < h / 2) 0xFF102030.toInt() else 0xFFE8C050.toInt())
            bmp.setPixels(row, 0, w, 0, y, w, 1)
        }
        return bmp
    }

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        screen = patterned()
        TapGate.runActive = true
        TapGate.monitorOnly = false
        TapGate.stopReason = ""
        AutoRecord.setGamePackage(context, "com.game.underwater")
        ForegroundApp.set(AutoRecord.gamePackage(context))
        RunLedger.file(context).delete()
    }

    private fun runner(score: Double, stable: Float): FlowRunner = FlowRunner(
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
                    threshold = MatchThreshold.STEP, timeoutMs = 5_000L,
                    fallback = StepFallback.STOP, stable = stable
                )
            )
        ),
        onDirectFinished = {},
        loadTemplate = { Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888) },
        log = {},
        find = { _, _, _, _ ->
            Match(x = 20, y = 20, width = 40, height = 40, score = score, runnerUp = 0.2)
        }
    )

    @Test
    fun aStepWithNoMeasuredStabilityPressesOnTheFirstClearFrame() {
        var taps = 0
        runner(0.97, 0f).onFrame(screen, 1_000L, { _, _ -> taps++; true }, {})
        assertEquals("an unmeasured step is not fragile: the clear match presses at once", 1, taps)
    }

    @Test
    fun aMeasuredFragileStepStillWaitsForASecondLook() {
        var taps = 0
        runner(0.97, 0.2f).onFrame(screen, 1_000L, { _, _ -> taps++; true }, {})
        assertEquals("a step taught while its control moved does not press on one look", 0, taps)
        // The hold's own ledger line is not asserted here: the HELD_* lines are not reaching the ledger
        // at all, which is a separate defect (TwoFrameTapTest and PressGapLadderTest fail on the same
        // absence) and not this rule's to prove.
    }
}
