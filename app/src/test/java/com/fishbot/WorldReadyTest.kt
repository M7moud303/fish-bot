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
 * The run waits for the world instead of charging it to the event.
 *
 * A call, a pause on the bubble or a rotation used to spend the step's own retries: 4x12s, then
 * STEP_NOT_MATCHED, which blames the event, and three of those bench a row that was working and needs
 * a fresh teach. Nothing about the game was wrong on any of those frames - the game was simply not
 * what the frame showed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WorldReadyTest {

    private companion object {
        const val GAME = "com.game.underwater"
        const val OTHER = "com.android.dialer"
    }

    private lateinit var context: Context
    private lateinit var screen: Bitmap

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        screen = patterned()
        TapGate.runActive = true
        TapGate.monitorOnly = false
        TapGate.stopReason = ""
        AutoRecord.setGamePackage(context, GAME)
        // The gate compares the app in front against the package the app holds, and another test in
        // the same process can leave a different one behind: read it back instead of assuming it.
        ForegroundApp.set(AutoRecord.gamePackage(context).ifEmpty { GAME })
    }

    /** A frame with two brightness bands in it, so it is not a flat screen. */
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
                    timeoutMs = 1000L, fallback = StepFallback.STOP
                )
            )
        ),
        onDirectFinished = {},
        loadTemplate = { Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888) },
        log = {},
        find = { _, _, _, _ -> null }
    )

    @Test
    fun aFrameFromAnotherAppSuspendsInsteadOfTimingOut() {
        val run = runner()
        // The run starts on the game, so the step is really playing and its clock is running.
        run.onFrame(screen, 1_000L, { _, _ -> true }, {})
        assertFalse("precondition: the run is playing", run.isSuspended)

        // The phone rings: the capture now shows the dialer, and keeps showing it past the timeout.
        ForegroundApp.set(OTHER)
        var now = 1_000L
        repeat(4) {
            now += 500L
            run.onFrame(screen, now, { _, _ -> true }, {})
        }

        assertTrue("the run is waiting for the game", run.isSuspended)
        assertEquals(
            "waiting is not failing: nothing was charged to the event",
            "",
            TapGate.stopReason
        )
    }

    @Test
    fun aSlowCaptureIsNotAnAbsentGame() {
        // Two seconds between the frames this loop is handed, and two hundred between the frames the capture saw
        // arrive: the phone is slow at processing, the game was there the whole time. The gap the gate reads must be
        // the capture's, or a weak phone suspends the run, says «مستني اللعبة ترجع», and ends as WORLD_GONE with the
        // game on screen.
        val taps = ArrayList<Pair<Float, Float>>()
        val run = FlowRunner(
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
                        timeoutMs = 5000L, fallback = StepFallback.STOP
                    )
                )
            ),
            onDirectFinished = {},
            loadTemplate = { Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888) },
            log = {},
            find = { _, _, _, _ ->
                com.fishbot.record.Match(
                    x = 10, y = 10, width = 40, height = 40, score = 0.95, runnerUp = -1.0, chroma = 1.0
                )
            }
        )
        run.captureGapMs = 200L
        run.onFrame(screen, 1_000L, { x, y -> taps.add(x to y); true }, {})
        assertFalse("the first frame plays", run.isSuspended)

        run.captureGapMs = 200L
        run.onFrame(screen, 3_000L, { x, y -> taps.add(x to y); true }, {})
        assertFalse("a slow capture is not an absent game", run.isSuspended)

        // The press is a different rule from the gate, and the first version of this test confused them: a press needs
        // two looks that agree inside MatchThreshold.AGREEMENT_MS, so two frames two seconds apart can pass the gate
        // and still not be pressable - which is correct, and is why the run waits instead of pressing on a stale look.
        // A slow capture's next frame arrives close behind the last one, so this is what it actually delivers.
        run.captureGapMs = 200L
        run.onFrame(screen, 3_200L, { x, y -> taps.add(x to y); true }, {})
        assertTrue("and the press still happens: $taps", taps.isNotEmpty())
    }

    @Test
    fun aFlatFrameSuspends() {
        val run = runner()
        run.onFrame(screen, 1_000L, { _, _ -> true }, {})
        assertFalse("precondition: a picture of the game plays", run.isSuspended)

        // One flat frame is a capture that came back empty; a screen that stays flat is the screen
        // being off. Only the second one is the world being away - and the phone has to be asleep for
        // that reading to hold: with the screen on, two flat frames with the game in front is a capture
        // that has stopped seeing it, which is a stop of its own and not a suspend.
        screenOff()
        val black = Bitmap.createBitmap(540, 1200, Bitmap.Config.ARGB_8888)
        run.onFrame(black, 1_500L, { _, _ -> true }, {})
        assertFalse("one blank frame is a hiccup, not a stopped run", run.isSuspended)
        run.onFrame(black, 1_700L, { _, _ -> true }, {})

        assertTrue("a screen that stays one colour has no step on it", run.isSuspended)
        assertEquals("", TapGate.stopReason)
    }

    @Test
    fun aFlatFrameWithTheScreenOnIsABlindCaptureAndSaysSo() {
        // The game is in front and the phone is awake, and the frames come back one colour: that is the
        // capture that stopped seeing the screen, and suspending told him to wait for a game that was
        // already there. It stops, with its own line.
        val run = runner()
        run.onFrame(screen, 1_000L, { _, _ -> true }, {})
        val black = Bitmap.createBitmap(540, 1200, Bitmap.Config.ARGB_8888)
        run.onFrame(black, 1_500L, { _, _ -> true }, {})
        run.onFrame(black, 1_700L, { _, _ -> true }, {})
        assertEquals(StopWhy.BLIND_CAPTURE.line(), TapGate.stopReason)
    }

    /** The phone's screen off, as the runner reads it: one system fact, and it decides suspend vs stop. */
    private fun screenOff() {
        val power = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        org.robolectric.Shadows.shadowOf(power).setIsInteractive(false)
    }

    @Test
    fun threeMinutesOfSuspensionStopsSayingTheGameIsGone() {
        val run = runner()
        run.onFrame(screen, 1_000L, { _, _ -> true }, {})
        ForegroundApp.set(OTHER)
        run.onFrame(screen, 2_000L, { _, _ -> true }, {})
        assertTrue("waiting", run.isSuspended)

        // Three minutes later the game was never opened again.
        run.onFrame(screen, 2_000L + 180_000L, { _, _ -> true }, {})

        assertEquals(
            "the run stops, and says it is the game that is not there",
            StopWhy.WORLD_GONE.line(),
            TapGate.stopReason
        )
        assertFalse("and it does not bench the row for it", StopWhy.WORLD_GONE.blamesTheEvent)
    }

    @Test
    fun theStepClockStartsAgainOnResume() {
        val run = runner()
        run.onFrame(screen, 1_000L, { _, _ -> true }, {})

        // A call long enough to burn the step's timeout several times over.
        ForegroundApp.set(OTHER)
        run.onFrame(screen, 1_500L, { _, _ -> true }, {})
        run.onFrame(screen, 2_000L, { _, _ -> true }, {})
        assertEquals("nothing timed out while the world was away", "", TapGate.stopReason)

        // Back on the game: the step starts its clock here, not where it left off.
        ForegroundApp.set(GAME)
        run.onFrame(screen, 2_500L, { _, _ -> true }, {})
        assertFalse("playing again", run.isSuspended)
        run.onFrame(screen, 3_000L, { _, _ -> true }, {})
        assertEquals(
            "half a second into the step is not a timeout, whatever the call cost",
            "",
            TapGate.stopReason
        )

        // And the clock is really running: the step's own second runs out.
        run.onFrame(screen, 3_600L, { _, _ -> true }, {})
        assertEquals(StopWhy.STEP_TIMEOUT.line(), TapGate.stopReason)
    }
}
