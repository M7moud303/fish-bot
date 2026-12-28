package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.Flow
import com.fishbot.record.FlowEvent
import com.fishbot.record.FlowRunner
import com.fishbot.record.FlowState
import com.fishbot.record.FlowStep
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.record.StopWhy
import com.fishbot.safety.TapGate
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.GameProfiles
import com.fishbot.store.SharedStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * A stopped run leaves its own numbers on the row.
 *
 * The store keeps a LastRun - when, how long, how far it got, how many touches, how many steps on the first
 * try, why it stopped - and the runner is the only thing that knows any of it. Until this it passed none of
 * it, so every row could say why it stopped and never how far it got, and the run card's bar had nothing to
 * draw. The numbers are asserted as numbers, because a field that is written as zero everywhere looks
 * exactly like a field that is filled in.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class LastRunFilledTest {

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private lateinit var template: Bitmap

    @Before
    fun setUp() {
        TestGlobals.reset()
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
        screen = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        template = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        TapGate.stopReason = ""
    }

    /** The row as the store keeps it, so the write has somewhere to land. */
    private fun seed(rowId: String) {
        val image = File(SharedStore.imagesDir(context), "row-$rowId-path-0.png").apply { writeBytes(byteArrayOf(1)) }
        File(SharedStore.windowDir(context), "$rowId.json").writeText(
            JSONObject().put("id", rowId).put("name", rowId)
                .put("path", JSONArray().put(JSONObject().put("id", "path-0").put("image", image.absolutePath)))
                .put("play", JSONArray()).toString(2)
        )
    }

    private fun event(id: String, steps: Int) = FlowEvent(
        id = id,
        name = "مسار",
        entry = "/tmp/e.png",
        steps = (0 until steps).map { i ->
            FlowStep(
                id = "step-$i",
                image = "/tmp/t.png",
                action = if (i == steps - 1) StepAction.FINISHED else StepAction.TAP,
                timeoutMs = 1_000L,
                fallback = StepFallback.STOP
            )
        }
    )

    /** A run whose step is never found and whose screen holds none of the app's pictures. */
    private fun runToUnknownScreen(id: String, steps: Int): FlowRunner {
        val run = FlowRunner(
            context = context,
            flow = Flow(emptyList()),
            state = FlowState(context),
            monitorOnly = false,
            accountConfirmed = true,
            onlyEventId = null,
            directEvent = event(id, steps),
            onDirectFinished = {},
            loadTemplate = { template },
            log = {},
            find = { _, _, _, _ -> null }
        )
        var now = 1_000_000L
        repeat(20) {
            now += 200
            run.onFrame(screen, now, { _, _ -> true }, {})
        }
        return run
    }

    @Test
    fun aStoppedRunWritesHowFarItGotAndWhy() {
        seed("last-run")
        val run = runToUnknownScreen("last-run", steps = 3)
        assertTrue("the run stopped: ${run.status}", run.isAborted)

        val row = EventRows.get(context, "last-run")
        assertTrue("the row was not written at all", row != null)
        assertEquals("the row does not know how many steps the run was for", 3, row!!.lastRunOf)
        assertEquals("and it does not know how far the run got", 0, row.lastRunDone)
        assertTrue("the row was not dated", row.lastRunAt > 0L)
        assertEquals(
            "and the reason it stopped is not the one it stopped for",
            StopWhy.UNKNOWN_SCREEN.line(),
            row.lastRunWhy
        )
    }
}
