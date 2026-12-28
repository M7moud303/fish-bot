package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.capture.ForegroundApp
import com.fishbot.record.Flow
import com.fishbot.record.FlowEvent
import com.fishbot.record.FlowRunner
import com.fishbot.record.FlowState
import com.fishbot.record.FlowStep
import com.fishbot.record.Match
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.safety.TapGate
import com.fishbot.store.AccountStore
import com.fishbot.store.EventStore
import com.fishbot.store.GameProfiles
import com.fishbot.store.SharedStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The rehearsal a repaired row owes, run by the runner rather than written into a file nobody reads.
 *
 * markVerify is written when a step's picture or fallback is replaced, and EventStore.verifyNext is the flag it sets.
 * Until this, nothing asked for it: the repair was a note to nobody, and the next run pressed with a picture nobody had
 * watched. A rehearsal presses nothing - the pictures are the claim being tested - and its verdict is the only thing
 * that can clear the flag.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class VerifyPassTest {

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private lateinit var template: Bitmap

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
        screen = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        template = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        ForegroundApp.set("com.game.underwater")
    }

    /** The row as the store keeps it: a window document with one step and a picture on disk. */
    private fun seed(rowId: String) {
        val image = File(SharedStore.imagesDir(context), "row-$rowId-path-0.png").apply { writeBytes(byteArrayOf(1)) }
        File(SharedStore.windowDir(context), "$rowId.json").writeText(
            JSONObject().put("id", rowId).put("name", rowId)
                .put("path", JSONArray().put(JSONObject().put("id", "path-0").put("image", image.absolutePath)))
                .put("play", JSONArray()).toString(2)
        )
    }

    private fun event(id: String, fallbacks: List<StepFallback>): FlowEvent = FlowEvent(
        id = id,
        name = "مسار",
        entry = "/tmp/t.png",
        steps = fallbacks.mapIndexed { i, fallback ->
            FlowStep(
                id = "step-$i",
                image = "/tmp/t.png",
                action = if (i == fallbacks.lastIndex) StepAction.FINISHED else StepAction.TAP,
                timeoutMs = 1000L,
                fallback = fallback
            )
        }
    )

    private fun runner(
        event: FlowEvent,
        taps: MutableList<Pair<Float, Float>>,
        find: (Int) -> Match?
    ): FlowRunner {
        var look = 0
        return FlowRunner(
            context = context,
            flow = Flow(emptyList()),
            state = FlowState(context),
            monitorOnly = false,
            accountConfirmed = true,
            onlyEventId = null,
            directEvent = event,
            onDirectFinished = {},
            loadTemplate = { template },
            log = {},
            find = { _, _, _, _ -> find(look++) }
        )
    }

    private fun drive(run: FlowRunner, taps: MutableList<Pair<Float, Float>>, frames: Int = 12) {
        var now = 1_000L
        repeat(frames) {
            now += 1_000L
            run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})
        }
    }

    @Test
    fun aCleanRehearsalPressesNothingAndConfirmsTheRepair() {
        seed("repaired")
        EventStore.markVerify(context, "repaired")
        val taps = ArrayList<Pair<Float, Float>>()
        val run = runner(event("repaired", listOf(StepFallback.RETRY, StepFallback.RETRY)), taps) {
            Match(x = 10, y = 10, width = 40, height = 40, score = 0.95)
        }
        drive(run, taps)

        assertTrue("a rehearsal is not allowed to press: $taps", taps.isEmpty())
        assertFalse("every step matched, so the repair is confirmed", EventStore.verifyNext(context, "repaired"))
        assertFalse("and the row is not left in his review queue", EventStore.isUnderReview(context, "repaired"))
    }

    @Test
    fun aRehearsalThatStopsSaysWhereItStopped() {
        seed("stopped")
        EventStore.markVerify(context, "stopped")
        val taps = ArrayList<Pair<Float, Float>>()
        // One step, never found, and its fallback is STOP: the rehearsal ends without reaching the event's end.
        val run = runner(event("stopped", listOf(StepFallback.STOP)), taps) { null }
        drive(run, taps, frames = 6)

        assertTrue("a rehearsal presses nothing: $taps", taps.isEmpty())
        assertTrue("the verdict was never reached, so the flag stays", EventStore.verifyNext(context, "stopped"))
        assertTrue("and the row says it was rehearsed and stopped", EventStore.isUnderReview(context, "stopped"))
        val reason = EventStore.reviewReason(context, "stopped")
        assertTrue("with where it stopped: $reason", reason.startsWith("rehearsal stopped at 1/1"))
        assertTrue("and why: $reason", reason.contains(":"))
    }

    /**
     * The rehearsal half, and it is the opposite answer on purpose.
     *
     * In a rehearsal nothing is pressed, so an optional step - the SKIP fallback that exists for exactly
     * that - is always skipped, because its control is not on the screen yet. A skip cannot tell him
     * anything about whether a repaired picture matches, which is the only question a rehearsal asks, so
     * a rehearsal that reaches the end is clean however much it walked past.
     *
     * There is no normal-run half of this case to keep beside it: settleVerify returns before it reads
     * anything unless the run is a rehearsal, so a run that is not one leaves the flag exactly where it
     * was and asserts nothing. The strict rule for a run that presses is the `skippedSteps == 0` clause in
     * the runner's own expression, and it is unchanged - it is simply not observable from here.
     */
    @Test
    fun aRehearsalThatReachesTheEndWalksPastOptionalStepsAndIsClean() {
        seed("rehearsed")
        EventStore.markVerify(context, "rehearsed")
        val taps = ArrayList<Pair<Float, Float>>()
        val run = runner(event("rehearsed", listOf(StepFallback.SKIP, StepFallback.RETRY)), taps) { look ->
            if (look < 3) null else Match(x = 10, y = 10, width = 40, height = 40, score = 0.95)
        }
        drive(run, taps)

        assertTrue("a rehearsal presses nothing: $taps", taps.isEmpty())
        assertFalse(
            "a rehearsal that reached the end cleared the flag, whatever it walked past",
            EventStore.verifyNext(context, "rehearsed")
        )
    }
}
