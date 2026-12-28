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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A stale entry picture is not an event that is not there.
 *
 * Discovery asked only yes or no, so a list redrawn with new art looked exactly like an empty list: nothing
 * benched, nothing offered, no picture refreshed, and he was told the game was empty. The band the recut already
 * trusts separates the two, and this says which it was, with the number.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StaleEntryTest {

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private lateinit var entry: Bitmap

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        screen = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        entry = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        FlowState(context).resetToday()
    }

    private fun flow() = Flow(
        listOf(
            FlowEvent(
                id = "rowpath:spear",
                name = "الصيد",
                entry = "/tmp/spear.png",
                steps = listOf(FlowStep("s0", "/tmp/spear.png", StepAction.TAP, 1_000L, StepFallback.STOP))
            )
        )
    )

    private fun runner(score: Double, lines: MutableList<String>): FlowRunner = FlowRunner(
        context = context,
        flow = flow(),
        state = FlowState(context),
        monitorOnly = false,
        accountConfirmed = true,
        onlyEventId = null,
        loadTemplate = { entry },
        log = { line -> lines.add(line) },
        find = { _, _, _, threshold -> if (score >= threshold) Match(10, 10, 40, 40, score, -1.0, templateScale = 1f) else null }
    )

    private fun drive(run: FlowRunner) {
        var now = 1_000_000L
        repeat(3) {
            now += 1_000
            run.onFrame(screen, now, { _, _ -> true }, {})
        }
    }

    @Test
    fun aPictureUnderTheLineButOverTheBandIsSaidWithItsScore() {
        val lines = ArrayList<String>()
        drive(runner(0.58, lines))
        assertTrue(
            "the log says the pictures are stale and gives the number: $lines",
            lines.any { it.contains("صور الدخول بقت قديمة") && it.contains("الصيد") && it.contains("0.58") }
        )
    }

    @Test
    fun aPictureBelowTheBandStaysSilent() {
        val lines = ArrayList<String>()
        drive(runner(0.30, lines))
        assertTrue(
            "nothing is claimed about a picture that was not recognised at all: $lines",
            lines.none { it.contains("صور الدخول بقت قديمة") }
        )
    }
}
