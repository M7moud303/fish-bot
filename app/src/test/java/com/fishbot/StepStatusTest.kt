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
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.safety.TapGate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The status line tells him where he is, not what the step is called.
 *
 * The runner composed the line from the step's id - a file-shaped string he has never seen - so a
 * minute-long, forty-step run showed him nothing about how far through it he was. The line carries the
 * ordinal now, and the id never reaches it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StepStatusTest {

    private companion object {
        const val GAME = "com.game.underwater"
        const val CLEAR = 0.97
    }

    private lateinit var context: Context
    private lateinit var screen: Bitmap

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        screen = Bitmap.createBitmap(540, 960, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        // Monitor mode: the line is composed and nothing leaves the app, which is exactly what this
        // test is about.
        TapGate.monitorOnly = true
        TapGate.stopReason = ""
        AutoRecord.setGamePackage(context, GAME)
        ForegroundApp.set(AutoRecord.gamePackage(context).ifEmpty { GAME })
    }

    private fun runner(steps: Int) = FlowRunner(
        context = context,
        flow = Flow(emptyList()),
        state = FlowState(context),
        monitorOnly = true,
        accountConfirmed = true,
        onlyEventId = null,
        directEvent = FlowEvent(
            id = "row-x", name = "مسار", entry = "/tmp/t.png",
            steps = (0 until steps).map { i ->
                FlowStep(
                    id = "step-$i", image = "/tmp/t.png", action = StepAction.TAP,
                    timeoutMs = 20_000L, fallback = StepFallback.STOP
                )
            }
        ),
        onDirectFinished = {},
        loadTemplate = { Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888) },
        log = {},
        find = { _, _, _, _ -> Match(x = 100, y = 100, width = 40, height = 40, score = CLEAR, runnerUp = 0.2) }
    )

    @Test
    fun theLineNamesThePositionAndNeverTheId() {
        val run = runner(steps = 20)
        run.onFrame(screen, 1_000L, { _, _ -> true }, {}, frameAtMs = 1_000L)

        assertTrue(
            "the first step of twenty says so",
            run.status.contains("خطوة 1 من 20")
        )
        assertFalse("and the step's id is not in the line", run.status.contains("step-0"))
    }

    @Test
    fun theSecondStepCountsFromTwo() {
        val run = runner(steps = 20)
        run.onFrame(screen, 1_000L, { _, _ -> true }, {}, frameAtMs = 1_000L)
        run.onFrame(screen, 1_300L, { _, _ -> true }, {}, frameAtMs = 1_300L)

        assertTrue(
            "the step after it is step two",
            run.status.contains("خطوة 2 من 20")
        )
        assertFalse("and never the id", run.status.contains("step-1"))
    }
}
