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
import com.fishbot.record.StopWhy
import com.fishbot.safety.TapGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A step the row says may be missing is walked past instead of stopping the run.
 *
 * Collecting what is waiting, starting a build, starting research: those are idempotent, and on a day
 * when the mine is already collected the screen the step was taught on is not there. That is
 * StepFallback.SKIP, which until now was a no-op that aborted the run and blamed the event.
 *
 * Two steps never skip whatever the row says. The first, because the entry picture is how the row is
 * recognised at all. The last, because it is the press that ends the stage. Both stop instead, so a
 * skip cannot walk the bot into a press nobody verified.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SkipStepTest {

    private lateinit var context: Context
    private lateinit var one: Bitmap
    private lateinit var two: Bitmap
    private lateinit var three: Bitmap

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        one = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        two = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        three = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        TapGate.stopReason = ""
    }

    /**
     * Two brightness bands, so the frame is not the flat one the world gate refuses, plus a block in the corner
     * the matcher reports.
     *
     * [tone] is what that block is painted. The runner judges a press by whether the screen answered it INSIDE
     * the box it pressed, so two frames with different tones are a screen that answered. This fixture used to
     * hand the run the same frame three times: nothing was ever answered, the second press was held as a dead
     * tap, and the walk-past test counted one press where it asserts two - a fixture that could not pass
     * whatever the ladder did, which is how it stayed red with the ladder live.
     */
    private fun patterned(tone: Int = 0xFF102030.toInt(), w: Int = 540, h: Int = 1200): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val row = IntArray(w)
        for (y in 0 until h) {
            java.util.Arrays.fill(row, if (y < h / 2) 0xFF102030.toInt() else 0xFFE8C050.toInt())
            if (y < 100) for (x in 0 until 100) row[x] = tone
            bmp.setPixels(row, 0, w, 0, y, w, 1)
        }
        return bmp
    }

    private fun step(id: String, path: String, fallback: StepFallback) = FlowStep(
        id = id, image = path, action = StepAction.TAP, timeoutMs = 1000L, fallback = fallback
    )

    private fun runner(
        taps: MutableList<Pair<Float, Float>>,
        steps: List<FlowStep>,
        onScreen: Set<String>
    ) = FlowRunner(
        context = context,
        flow = Flow(emptyList()),
        state = FlowState(context),
        monitorOnly = false,
        accountConfirmed = true,
        onlyEventId = null,
        directEvent = FlowEvent(id = "row-x", name = "مسار", entry = "one.png", steps = steps),
        onDirectFinished = {},
        loadTemplate = { path ->
            when (path) {
                "one.png" -> one
                "two.png" -> two
                else -> three
            }
        },
        log = {},
        find = { _, template, _, _ ->
            val hit = (template === one && "one.png" in onScreen) ||
                (template === two && "two.png" in onScreen) ||
                (template === three && "three.png" in onScreen)
            if (hit) Match(x = 20, y = 20, width = 40, height = 40, score = 0.99, runnerUp = 0.2) else null
        }
    )

    private fun tap(taps: MutableList<Pair<Float, Float>>): (Float, Float) -> Boolean =
        { x, y -> taps.add(x to y); true }

    @Test
    fun aStepThatMayBeMissingIsWalkedPastAndTheRunGoesOn() {
        val taps = ArrayList<Pair<Float, Float>>()
        val run = runner(
            taps,
            listOf(
                step("step-0", "one.png", StepFallback.STOP),
                step("step-1", "two.png", StepFallback.SKIP),
                step("step-2", "three.png", StepFallback.STOP)
            ),
            onScreen = setOf("one.png", "three.png")
        )
        val now = android.os.SystemClock.elapsedRealtime() + 60_000L
        // Three looks at the missing step before its 1000ms runs out, then a fourth past it: the app
        // blames a step only after minLooksBeforeBlame looks, and a fixture that gives it one is asking
        // the fair-look guard its question instead of the ladder's.
        run.onFrame(patterned(), now, tap(taps), {})                              // the entry step
        run.onFrame(patterned(0xFFFFFFFF.toInt()), now + 200L, tap(taps), {})     // the chore, look 1
        run.onFrame(patterned(0xFF808080.toInt()), now + 400L, tap(taps), {})     // look 2
        run.onFrame(patterned(0xFFFFFFFF.toInt()), now + 600L, tap(taps), {})     // look 3
        run.onFrame(patterned(0xFF808080.toInt()), now + 1_200L, tap(taps), {})   // past its window: skip
        run.onFrame(patterned(), now + 1_400L, tap(taps), {})                     // the step after it

        assertEquals("a missing chore is not a failure", "", TapGate.stopReason)
        assertEquals("one step was walked past", 1, run.skippedSteps)
        assertEquals("and both steps that were there were pressed", 2, taps.size)
    }

    @Test
    fun theEntryStepNeverSkips() {
        val taps = ArrayList<Pair<Float, Float>>()
        val run = runner(
            taps,
            listOf(
                step("step-0", "one.png", StepFallback.SKIP),
                step("step-1", "two.png", StepFallback.STOP)
            ),
            onScreen = setOf("two.png")
        )
        val now = android.os.SystemClock.elapsedRealtime() + 60_000L
        // The entry press, then three looks and a fourth past the window, as above.
        run.onFrame(patterned(), now, tap(taps), {})
        run.onFrame(patterned(0xFFFFFFFF.toInt()), now + 200L, tap(taps), {})
        run.onFrame(patterned(0xFF808080.toInt()), now + 400L, tap(taps), {})
        run.onFrame(patterned(0xFFFFFFFF.toInt()), now + 600L, tap(taps), {})
        run.onFrame(patterned(0xFF808080.toInt()), now + 1_200L, tap(taps), {})

        assertEquals(
            "the entry picture is how the row is recognised: it stops",
            StopWhy.STEP_TIMEOUT.line(),
            TapGate.stopReason
        )
        assertEquals("and nothing was walked past", 0, run.skippedSteps)
    }

    @Test
    fun theLastStepNeverSkips() {
        val taps = ArrayList<Pair<Float, Float>>()
        val run = runner(
            taps,
            listOf(
                step("step-0", "one.png", StepFallback.STOP),
                step("step-1", "two.png", StepFallback.SKIP)
            ),
            onScreen = setOf("one.png")
        )
        val now = android.os.SystemClock.elapsedRealtime() + 60_000L
        // The entry press, then three looks and a fourth past the window, as above.
        run.onFrame(patterned(), now, tap(taps), {})
        run.onFrame(patterned(0xFFFFFFFF.toInt()), now + 200L, tap(taps), {})
        run.onFrame(patterned(0xFF808080.toInt()), now + 400L, tap(taps), {})
        run.onFrame(patterned(0xFFFFFFFF.toInt()), now + 600L, tap(taps), {})
        run.onFrame(patterned(0xFF808080.toInt()), now + 1_200L, tap(taps), {})

        assertEquals(
            "the last press is what ends the stage: it stops",
            StopWhy.STEP_TIMEOUT.line(),
            TapGate.stopReason
        )
        assertEquals(0, run.skippedSteps)
    }

    @Test
    fun aStepThatIsNotAllowedToSkipStillStopsTheRun() {
        val taps = ArrayList<Pair<Float, Float>>()
        val run = runner(
            taps,
            listOf(
                step("step-0", "one.png", StepFallback.STOP),
                step("step-1", "two.png", StepFallback.STOP),
                step("step-2", "three.png", StepFallback.STOP)
            ),
            onScreen = setOf("one.png", "three.png")
        )
        val now = android.os.SystemClock.elapsedRealtime() + 60_000L
        // The entry press, then three looks and a fourth past the window, as above.
        run.onFrame(patterned(), now, tap(taps), {})
        run.onFrame(patterned(0xFFFFFFFF.toInt()), now + 200L, tap(taps), {})
        run.onFrame(patterned(0xFF808080.toInt()), now + 400L, tap(taps), {})
        run.onFrame(patterned(0xFFFFFFFF.toInt()), now + 600L, tap(taps), {})
        run.onFrame(patterned(0xFF808080.toInt()), now + 1_200L, tap(taps), {})

        assertEquals(
            "STOP is still STOP",
            StopWhy.STEP_TIMEOUT.line(),
            TapGate.stopReason
        )
        assertEquals(0, run.skippedSteps)
    }
}
