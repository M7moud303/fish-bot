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
import com.fishbot.safety.TapGate
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A step repeats because he said so, not because the recorder counted a second press.
 *
 * `repeat` was a merge marker: two presses on the same place inside the recording window became one step with a
 * count. The runner read that count as an instruction, so a finger that bounced once became up to twelve presses at
 * 250ms on a screen nobody chose. An unconfirmed repeat now plays a single press, like any other tap.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class RepeatConfirmTest {

    private lateinit var context: Context
    private lateinit var screen: Bitmap

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        screen = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        TapGate.stopReason = ""
        TapGate.lastTapRefusal = ""
        PopupGate.reset()
        TreeSnapshot.clear()
        ForegroundApp.clearForTest()
        FlowState(context).resetToday()
        AutoRecord.setGamePackage(context, "com.thegame.fishing")
    }

    private fun event(step: FlowStep) = FlowEvent(
        id = "rowpath:repeat", name = "الصيد", entry = "/tmp/e.png", steps = listOf(step)
    )

    private fun tapsFor(step: FlowStep): Int {
        val taps = ArrayList<Pair<Float, Float>>()
        val run = FlowRunner(
            context = context,
            flow = Flow(emptyList()),
            state = FlowState(context),
            monitorOnly = false,
            accountConfirmed = true,
            onlyEventId = null,
            directEvent = event(step),
            loadTemplate = { Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888) },
            log = {},
            find = { _, _, _, _ -> Match(10, 10, 40, 40, 0.95, -1.0, templateScale = 1f) }
        )
        var now = 1_000_000L
        repeat(20) {
            now += 250
            run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})
        }
        return taps.size
    }

    @Test
    fun aRepeatTheRecorderMarkedIsOnePressUntilHeConfirmsIt() {
        val taps = tapsFor(
            FlowStep("s0", "/tmp/s0.png", StepAction.TAP, 1_000L, StepFallback.STOP, repeat = true)
        )
        assertTrue("one press, not twelve: $taps", taps <= 1)
    }

    @Test
    fun aRepeatHeConfirmedRepeats() {
        val taps = tapsFor(
            FlowStep(
                "s0", "/tmp/s0.png", StepAction.TAP, 1_000L, StepFallback.STOP,
                repeat = true, repeatChosen = true
            )
        )
        assertTrue("a confirmed repeat keeps pressing: $taps", taps > 1)
    }

    @Test
    fun aPlainStepIsStillOnePress() {
        assertTrue(tapsFor(FlowStep("s0", "/tmp/s0.png", StepAction.TAP, 1_000L, StepFallback.STOP)) <= 1)
    }
}
