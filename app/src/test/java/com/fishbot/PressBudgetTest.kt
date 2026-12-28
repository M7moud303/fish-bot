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
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * How old a frame may be when a press leaves follows the phone.
 *
 * A fixed 250ms was a line drawn for a cool phone. On a hot one the search alone takes 200 to 400ms, so every
 * press was skipped as late, the step was never pressed, and the timeout concluded - correctly, but after the
 * damage - that the phone could not keep up. The budget is now one frame gap, held between the cool-phone floor
 * and the slow-gap ceiling: a slow phone presses on the freshest frame it can produce, and a phone past the
 * ceiling still refuses, because a press aimed where the control used to be is worse than no press.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PressBudgetTest {

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private lateinit var template: Bitmap

    @Before
    fun setUp() {
        TestGlobals.reset()
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        FlowState(context).resetToday()
        screen = patterned()
        template = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        TapGate.stopReason = ""
        TapGate.reset()
    }

    /** Two brightness bands, so the frame is not the flat one the world gate refuses. */
    private fun patterned(w: Int = 540, h: Int = 1200): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val row = IntArray(w)
        for (y in 0 until h) {
            java.util.Arrays.fill(row, if (y < h / 2) 0xFF102030.toInt() else 0xFFE8C050.toInt())
            bmp.setPixels(row, 0, w, 0, y, w, 1)
        }
        return bmp
    }

    /**
     * One step, pressed if the frame in hand is fresh enough for this phone.
     *
     * [gapMs] is how far apart the frames arrive, which is the phone's own speed; [ageMs] is how old the frame
     * is when the press is decided, which is the search time on top of that.
     */
    private fun presses(gapMs: Long, ageMs: Long): Int {
        val taps = ArrayList<Pair<Float, Float>>()
        val run = FlowRunner(
            context = context,
            flow = Flow(emptyList()),
            state = FlowState(context),
            monitorOnly = false,
            accountConfirmed = true,
            onlyEventId = null,
            directEvent = FlowEvent(
                id = "row-press-budget",
                name = "مسار",
                entry = "/tmp/e.png",
                steps = listOf(FlowStep("step-0", "/tmp/t.png", StepAction.TAP, 4_000L, StepFallback.STOP))
            ),
            onDirectFinished = {},
            loadTemplate = { template },
            log = {},
            find = { _, _, _, _ -> Match(10, 10, 40, 40, 0.95, -1.0, templateScale = 1f) }
        )
        var now = 1_000_000L
        repeat(4) {
            now += gapMs
            run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {}, frameAtMs = now - ageMs)
        }
        return taps.size
    }

    @Test
    fun aHotPhonePressesOnAFrameItCouldNotHavePressedOnBefore() {
        // 400ms frames and a 350ms old frame: over the old fixed floor of 250, under this phone's own gap.
        assertEquals("a slow phone refused to press on its freshest frame", 1, presses(gapMs = 400L, ageMs = 350L))
    }

    @Test
    fun aFreshPhoneBehavesExactlyAsItAlwaysDid() {
        // 120ms frames and a 200ms old frame: under the floor, so the press goes as it always has.
        assertEquals("a cool phone stopped pressing", 1, presses(gapMs = 120L, ageMs = 200L))
    }

    @Test
    fun aFrameOlderThanThePhoneItselfStillIsNotPressed() {
        // 200ms frames and a 900ms old frame: the frame is four gaps stale, so it is not a picture of now.
        assertEquals("a stale frame was pressed anyway", 0, presses(gapMs = 200L, ageMs = 900L))
    }

    @Test
    fun aPhonePastTheCeilingStillRefuses() {
        // 900ms frames and an 850ms old frame: past the slow-gap ceiling, so the budget is capped and the press
        // is refused. A press aimed where the control used to be is worse than no press.
        assertEquals("a phone past the ceiling pressed on a stale frame", 0, presses(gapMs = 900L, ageMs = 850L))
    }
}
