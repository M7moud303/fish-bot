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
 * The census does not only say that the screen is known: it says which screen it is.
 *
 * "The step is missing" is one fact. "The step is missing on the screen that belongs to «كهف»" is the one he can
 * act on, because it says where the run actually was when it stopped.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class CensusLabelTest {

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private lateinit var first: Bitmap
    private lateinit var second: Bitmap

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        screen = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        first = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        second = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        FlowState(context).resetToday()
        RunLedger.file(context).delete()
    }

    private fun flow() = Flow(
        listOf(
            FlowEvent(
                id = "rowpath:cave",
                name = "كهف",
                entry = "/tmp/cave.png",
                steps = listOf(FlowStep("c0", "/tmp/cave.png", StepAction.TAP, 1_000L, StepFallback.STOP))
            ),
            FlowEvent(
                id = "rowpath:spear",
                name = "الصيد",
                entry = "/tmp/spear.png",
                steps = listOf(FlowStep("s0", "/tmp/spear-step.png", StepAction.TAP, 1_000L, StepFallback.STOP))
            )
        )
    )

    private fun runner(lines: MutableList<String>): FlowRunner {
        val templates = mapOf(
            "/tmp/cave.png" to first,
            "/tmp/spear.png" to second,
            "/tmp/spear-step.png" to Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        )
        return FlowRunner(
            context = context,
            flow = flow(),
            state = FlowState(context),
            monitorOnly = false,
            accountConfirmed = true,
            onlyEventId = null,
            loadTemplate = { path -> templates[path] },
            log = { line -> lines.add(line) },
            // The cave's picture is on the screen; nothing else is, including the step the run is looking for.
            find = { _, template, _, threshold ->
                if (template === first && threshold <= 0.45) Match(10, 10, 40, 40, 0.71, -1.0, templateScale = 1f) else null
            }
        )
    }

    @Test
    fun theLogSaysWhichKnownScreenTheRunWasOn() {
        val lines = ArrayList<String>()
        val run = runner(lines)
        var now = 1_000_000L
        repeat(20) {
            now += 100
            run.onFrame(screen, now, { _, _ -> true }, {})
        }
        assertTrue(
            "the log names the screen it recognised, not just the step it could not find: $lines",
            lines.any { it.contains("«كهف»") && it.contains("الشاشة دي عليها") }
        )
    }

    @Test
    fun theLedgerLineCarriesTheNameToo() {
        val line = RunLedger.censusLine(5L, "rowpath:spear", "s0", 1, 0.71, "كهف")
        assertTrue(line.contains("census=1"))
        assertTrue(line.contains("best=0.71"))
        assertTrue(line.contains("seen=كهف"))
        assertEquals(
            "a census that saw nothing says nothing about what it saw",
            "t=5 census=0 best=- event=e step=s",
            RunLedger.censusLine(5L, "e", "s", 0, -1.0)
        )
    }
}
