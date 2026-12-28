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
 * A press is only ever made on the game's own screen.
 *
 * The matcher never asked whose screen it was looking at, and its scale chain exists to find a picture at another
 * size - so a thumbnail of a taught step on the app's own gallery page was a match, and a press there edits or
 * deletes that step. Fail open on an empty report: an unknown package must never stop a run.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ForegroundGateTest {

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private lateinit var template: Bitmap
    private val game = "com.thegame.fishing"

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        screen = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        template = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        FlowState(context).resetToday()
        ForegroundApp.clearForTest()
        PopupGate.reset()
        TreeSnapshot.clear()
        AutoRecord.setGamePackage(context, game)
    }

    private fun event() = FlowEvent(
        id = "rowpath:spear",
        name = "الصيد",
        entry = "/tmp/e.png",
        steps = listOf(
            FlowStep("step-0", "/tmp/s0.png", StepAction.TAP, 1_000L, StepFallback.STOP),
            FlowStep("step-1", "/tmp/s1.png", StepAction.FINISHED, 1_000L, StepFallback.STOP)
        )
    )

    private fun runner(taps: MutableList<Pair<Float, Float>>, lines: MutableList<String>): FlowRunner {
        return FlowRunner(
            context = context,
            flow = Flow(emptyList()),
            state = FlowState(context),
            monitorOnly = false,
            accountConfirmed = true,
            onlyEventId = null,
            directEvent = event(),
            loadTemplate = { template },
            log = { line -> lines.add(line) },
            find = { _, _, _, _ -> Match(10, 10, 40, 40, 0.95, -1.0, templateScale = 1f) }
        )
    }

    private fun drive(run: FlowRunner, taps: MutableList<Pair<Float, Float>>, frames: Int) {
        var now = 1_000_000L
        repeat(frames) {
            now += 100
            run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})
        }
    }

    @Test
    fun theGameGetsPressed() {
        ForegroundApp.set(game)
        val taps = ArrayList<Pair<Float, Float>>()
        val lines = ArrayList<String>()
        drive(runner(taps, lines), taps, 6)
        assertTrue("a press on the game's own screen", taps.isNotEmpty())
    }

    @Test
    fun anEmptyReportStillPressesBecauseUnknownIsNotAWall() {
        ForegroundApp.clearForTest()
        val taps = ArrayList<Pair<Float, Float>>()
        val lines = ArrayList<String>()
        drive(runner(taps, lines), taps, 6)
        assertTrue("nothing reported is not evidence he left", taps.isNotEmpty())
    }

    @Test
    fun theAppsOwnPageIsNeverPressedAndStopsTheRunAfterFiveFrames() {
        ForegroundApp.set(context.packageName)
        val taps = ArrayList<Pair<Float, Float>>()
        val lines = ArrayList<String>()
        val run = runner(taps, lines)
        drive(run, taps, 8)
        assertTrue("not one press on our own page", taps.isEmpty())
        assertTrue("and it stops", run.isAborted)
        assertTrue(
            "as a foreign screen, not as a broken step: ${run.status}",
            run.status.contains(StopWhy.NOT_THE_GAME.cause)
        )
        assertTrue(
            "the line names the package",
            lines.any { it.contains("اللعبة مش قدام") && it.contains(context.packageName) }
        )
    }

    @Test
    fun anotherAppBehavesLikeOurOwn() {
        ForegroundApp.set("com.some.other.app")
        val taps = ArrayList<Pair<Float, Float>>()
        val lines = ArrayList<String>()
        val run = runner(taps, lines)
        drive(run, taps, 8)
        assertTrue(taps.isEmpty())
        assertTrue(run.isAborted)
        assertTrue(run.status.contains(StopWhy.NOT_THE_GAME.cause))
    }

    @Test
    fun theStopDoesNotBlameTheRow() {
        // A row is benched after three real failures; a foreign screen is not one of them.
        assertFalse(StopWhy.NOT_THE_GAME.blamesTheEvent)
        assertEquals(0, com.fishbot.store.EventStore.consecutiveFailures(context, "rowpath:spear"))
    }
}
