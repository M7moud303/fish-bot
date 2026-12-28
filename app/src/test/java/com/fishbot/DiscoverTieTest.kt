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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Two rows the matcher cannot tell apart on one screen are neither of them played.
 *
 * The scan used to answer only "is this member's entry picture here", so two rows recognised on one frame
 * meant the first in list order played - and the guard that catches a wrong selection fires after the tap,
 * inside the wrong event. The refusal costs one scan; the wrong choice costs a whole event.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DiscoverTieTest {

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
    }

    private fun event(id: String, entry: String, name: String): FlowEvent = FlowEvent(
        id = id,
        name = name,
        entry = entry,
        steps = listOf(
            FlowStep("step-0", entry, StepAction.TAP, 1_000L, StepFallback.RETRY),
            FlowStep("step-1", entry, StepAction.FINISHED, 1_000L, StepFallback.RETRY)
        )
    )

    /** A runner whose matcher scores each entry picture with the number the test chose for it. */
    private fun runner(
        scores: Map<String, Double>,
        runnerUp: Double = -1.0,
        lines: MutableList<String>,
        taps: MutableList<Pair<Float, Float>>
    ): FlowRunner {
        val flow = Flow(
            listOf(
                event("rowpath:a", "/tmp/a.png", "صيد"),
                event("rowpath:b", "/tmp/b.png", "كهف")
            )
        )
        val templates = mapOf("/tmp/a.png" to first, "/tmp/b.png" to second)
        return FlowRunner(
            context = context,
            flow = flow,
            state = FlowState(context),
            monitorOnly = false,
            accountConfirmed = true,
            onlyEventId = null,
            loadTemplate = { path -> templates[path] },
            log = { line -> lines.add(line) },
            find = { _, template, _, _ ->
                val score = if (template === first) scores["a"]!! else scores["b"]!!
                Match(10, 10, 40, 40, score, runnerUp, templateScale = 1f)
            }
        )
    }

    private fun drive(run: FlowRunner, taps: MutableList<Pair<Float, Float>>, frames: Int = 4) {
        var now = 1_000_000L
        repeat(frames) {
            now += 1_000
            run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})
        }
    }

    @Test
    fun twoRowsWithinFiveHundredthsOfEachOtherAreBothRefused() {
        val lines = ArrayList<String>()
        val taps = ArrayList<Pair<Float, Float>>()
        val run = runner(mapOf("a" to 0.91, "b" to 0.93), lines = lines, taps = taps)
        drive(run, taps)
        assertTrue("nothing is pressed on a coin flip", taps.isEmpty())
        assertTrue(
            "and the log names both, not just that it found some",
            lines.any { it.contains("بيتعرفوا من نفس الشاشة") && it.contains("صيد") && it.contains("كهف") }
        )
    }

    @Test
    fun oneClearWinnerIsQueuedAndPlayedAsBefore() {
        val lines = ArrayList<String>()
        val taps = ArrayList<Pair<Float, Float>>()
        val run = runner(mapOf("a" to 0.95, "b" to 0.55), lines = lines, taps = taps)
        drive(run, taps, frames = 8)
        assertTrue("the clear one plays", taps.isNotEmpty())
        assertTrue("and nothing was refused", lines.none { it.contains("مش هختار") })
    }

    @Test
    fun oneMemberWithTheSameControlTwiceOnItsScreenIsRefusedToo() {
        // Its own runner-up is level with its score: the entry picture appears twice, so which one is the row
        // is a coin flip even though only one member matched.
        val lines = ArrayList<String>()
        val taps = ArrayList<Pair<Float, Float>>()
        val run = runner(mapOf("a" to 0.91, "b" to 0.10), runnerUp = 0.90, lines = lines, taps = taps)
        drive(run, taps)
        assertTrue(taps.isEmpty())
        assertTrue(lines.any { it.contains("بيتعرف من حاجتين على نفس الشاشة") })
    }

    @Test
    fun theThresholdIsTheBandTheRestOfTheAppAlreadyUses() {
        assertEquals(0.05, com.fishbot.record.MatchThreshold.TIE, 1e-9)
    }
}
