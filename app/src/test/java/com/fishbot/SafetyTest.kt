package com.fishbot

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The three promises that keep his screen his own, checked without a phone:
 * monitor mode dispatches nothing, a stopped run dispatches nothing, and two touches can never
 * leave closer together than the gate's gap.
 */
@RunWith(RobolectricTestRunner::class)
class SafetyTest {

    private lateinit var screen: Bitmap
    private lateinit var control: Bitmap

    private val logs = ArrayList<String>()

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        logs.clear()
        TapGate.monitorOnly = true
        TapGate.runActive = false
        TapGate.close("test")

        // A screen with one distinctive control drawn on it, and that control cut out as the
        // template, so a match is certain when the runner is allowed to look.
        screen = Bitmap.createBitmap(480, 800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(screen)
        canvas.drawColor(Color.rgb(24, 24, 24))
        val paint = Paint().apply { color = Color.rgb(240, 230, 200) }
        canvas.drawRect(100f, 300f, 160f, 360f, paint)
        paint.color = Color.rgb(20, 20, 20)
        canvas.drawRect(104f, 304f, 156f, 320f, paint)
        control = Bitmap.createBitmap(screen, 100, 300, 60, 60)
        // Every test starts with a clean day, so a previous test cannot leave the event marked done.
        FlowState(ApplicationProvider.getApplicationContext()).resetToday()
    }

    @After
    fun tearDown() {
        TapGate.monitorOnly = true
        TapGate.close("test done")
    }

    private fun flow(): Flow = Flow(
        listOf(
            FlowEvent(
                id = "event-1",
                name = "حدث 1",
                entry = "entry.png",
                steps = listOf(
                    FlowStep(
                        id = "step-1",
                        image = "control.png",
                        action = StepAction.TAP,
                        timeoutMs = 15000,
                        fallback = StepFallback.STOP,
                        repeat = true
                    )
                )
            )
        )
    )

    private fun runner(monitorOnly: Boolean): FlowRunner = FlowRunner(
        context = ApplicationProvider.getApplicationContext(),
        flow = flow(),
        state = FlowState(ApplicationProvider.getApplicationContext()),
        monitorOnly = monitorOnly,
        accountConfirmed = true,
        onlyEventId = null,
        // Every image the flow names resolves to the control, so the event is found on screen and
        // the step really reaches its tap branch.
        loadTemplate = { control },
        log = { line -> logs.add(line) },
        // A guaranteed hit: the tests are about the gates, not about image matching.
        find = { _, _, _, _ -> Match(100, 300, 60, 60, 0.99) }
    )

    @Test
    fun noOverlayCoversTheScreenAndTakesTouches() {
        val screenW = 1080
        val windows = listOf(
            "bubble" to OverlayWindows.bubble(200, 10, 10),
            "panel" to OverlayWindows.panel(636, 600, 0, 0),
            "marker" to OverlayWindows.marker()
        )
        for ((name, p) in windows) {
            val coversScreen = p.width == WindowManager.LayoutParams.MATCH_PARENT || p.width >= screenW
            assertTrue(
                "$name is $p.width wide: a window that covers the screen must be NOT_TOUCHABLE",
                !coversScreen || p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0
            )
            assertTrue(
                "$name must never take focus from the app underneath",
                p.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0
            )
        }
        assertTrue("the bubble must be smaller than the screen", OverlayWindows.bubble(200, 0, 0).width < screenW)
        assertTrue("the panel must be smaller than the screen", OverlayWindows.panel(636, 600, 0, 0).width < screenW)
        assertTrue(
            "the marker layer paints only",
            OverlayWindows.marker().flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0
        )
    }

    @Test
    fun theBubbleLongPressIsAStopTarget() {
        assertTrue(
            "a long hold on the bubble must count as a stop",
            BubbleGestures.isStopHold(downAt = 1_000L, upAt = 1_000L + BubbleGestures.STOP_HOLD_MS, dragging = false)
        )
        assertFalse(
            "a short tap opens the panel, it does not stop",
            BubbleGestures.isStopHold(downAt = 1_000L, upAt = 1_300L, dragging = false)
        )
        assertFalse(
            "dragging the bubble is not a stop",
            BubbleGestures.isStopHold(downAt = 1_000L, upAt = 3_000L, dragging = true)
        )
    }

    @Test
    fun theGateStartsClosed() {
        val gate = TapGate
        gate.monitorOnly = true
        gate.close("fresh")
        assertFalse("nothing may leave the app before a run is started by hand", gate.allow(1L))
    }

    @Test
    fun monitorModeNeverDispatches() {
        TapGate.monitorOnly = true
        TapGate.runActive = true
        var taps = 0
        val runner = runner(monitorOnly = true)
        // Fifty frames of the control sitting right there, which is exactly the situation that used
        // to hammer the screen.
        for (i in 0 until 50) {
            runner.onFrame(screen, 1000L + i * 100L, { _, _ -> taps++; true }, {})
        }
        assertEquals("monitor mode must not dispatch a single touch", 0, taps)
        assertTrue(
            "the monitor branch must actually have run",
            logs.any { it.contains("مراقبة") }
        )
    }

    @Test
    fun aStoppedRunNeverDispatches() {
        TapGate.monitorOnly = false
        TapGate.runActive = false
        var taps = 0
        val runner = runner(monitorOnly = false)
        for (i in 0 until 20) {
            runner.onFrame(screen, 2000L + i * 900L, { _, _ -> taps++; true }, {})
        }
        assertEquals("a closed gate must not dispatch a single touch", 0, taps)
    }

    @Test
    fun touchesNeverLeaveCloserThanTheGap() {
        TapGate.monitorOnly = false
        TapGate.runActive = true
        val now = SystemClock.uptimeMillis()
        TapGate.lastDispatchAt = now - TapGate.MIN_GAP_MS - 1L
        assertTrue(TapGate.allow(now))
        assertFalse("the second touch inside the gap must be refused", TapGate.allow(now + 50L))
        assertFalse(TapGate.allow(now + TapGate.MIN_GAP_MS - 1L))
        assertTrue(TapGate.allow(now + TapGate.MIN_GAP_MS + 1L))
    }

    @Test
    fun aLiveRunIsCappedAndLoopingStops() {
        TapGate.monitorOnly = false
        TapGate.runActive = true
        TapGate.lastDispatchAt = 0L
        var taps = 0
        var stopped = false
        val runner = runner(monitorOnly = false)
        // Same frame, minute after minute: the screen never changes, so the run must end itself
        // instead of repeating the touch forever.
        for (i in 0 until 200) {
            runner.onFrame(screen, 10_000L + i * 1000L, { _, _ -> taps++; true }, { stopped = true })
        }
        assertTrue("the tap branch must actually have run", taps >= 1)
        assertTrue("the run must stop by itself", stopped)
        assertTrue("the loop must be broken early, taps=$taps", taps <= 4)
        assertTrue(TapGate.stopReason.isNotEmpty())
    }
}
