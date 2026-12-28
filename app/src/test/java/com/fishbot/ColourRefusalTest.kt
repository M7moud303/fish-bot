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
import com.fishbot.record.MatchThreshold
import com.fishbot.record.PopupGate
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.record.StopWhy
import com.fishbot.safety.TapGate
import com.fishbot.store.EventStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The picture was on the screen and the colour was not close enough: the run says so, does not press, and does not
 * call the screen unknown.
 *
 * This is the line BN and BP could not be tested through before. The census needs a screen the app recognises, and
 * it asks the same injected finder every other look uses - so a finder that answers the census and nothing else is
 * enough to reach the branch, with no pictures on disk and no matcher.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ColourRefusalTest {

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

    private fun event() = FlowEvent(
        id = "rowpath:spear",
        name = "الصيد",
        entry = "/tmp/entry.png",
        steps = listOf(FlowStep("step-0", "/tmp/s0.png", StepAction.TAP, 1_000L, StepFallback.RETRY))
    )

    @Test
    fun aRefusedPlacementEndsTheRunWithItsOwnEndingAndNeverPresses() {
        val taps = ArrayList<Pair<Float, Float>>()
        val attempts = ArrayList<Pair<Match?, String>>()
        val lines = ArrayList<String>()
        val refused = Match(100, 200, 40, 40, 0.91, -1.0, templateScale = 1f, chroma = 0.31)
        val run = FlowRunner(
            context = context,
            flow = Flow(listOf(event())),
            state = FlowState(context),
            monitorOnly = false,
            accountConfirmed = true,
            onlyEventId = null,
            directEvent = event(),
            loadTemplate = { Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888) },
            log = { line -> lines.add(line) },
            // The census asks at its own threshold and the step asks at its own: this answers the census and
            // nothing else, which is what a screen holding the app's pictures but not the step looks like.
            find = { _, _, _, threshold ->
                if (threshold > 0.4 && threshold <= MatchThreshold.CENSUS + 0.001) {
                    Match(10, 10, 40, 40, 0.80, -1.0, templateScale = 1f)
                } else {
                    null
                }
            },
            lastRefused = { refused },
            onAttempt = { _, _, _, match, _, _, outcome, _, _, _ -> attempts.add(match to outcome) }
        )
        var now = 1_000_000L
        repeat(30) {
            now += 200
            run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})
        }

        assertTrue("not one press on a refused placement", taps.isEmpty())
        val recorded = attempts.firstOrNull()
        assertTrue("an attempt was recorded: ${attempts.size}", recorded != null)
        assertEquals("rejected:colour", recorded!!.second)
        assertEquals("with the refused placement's colour", 0.31, recorded.first!!.chroma, 1e-9)
        assertTrue(
            "its own ending, not an unknown screen: ${run.status}",
            run.status.contains(StopWhy.COLOUR_REFUSED.cause)
        )
        assertTrue(
            "and never the unknown-screen one",
            !run.status.contains(StopWhy.UNKNOWN_SCREEN.cause)
        )
        assertTrue(
            "the log says how near it came in both numbers",
            lines.any { it.contains("0.91") && it.contains("0.31") }
        )
        assertEquals("the row is not benched for a constant nobody measured", 0, EventStore.consecutiveFailures(context, "rowpath:spear"))
    }
}
