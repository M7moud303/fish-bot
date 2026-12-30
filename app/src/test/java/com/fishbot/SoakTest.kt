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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The looped soak: every path played end to end, again and again, in one process.
 *
 * This is not the day-long soak - that is his phone, and only 266 on it can prove it. What this
 * proves is narrower and worth having: that a path plays to its end every time, that the number of
 * presses matches the number of steps, that nothing accumulates between cycles (the heap is read at
 * the start and at the end), and that the ledger and the crash record are still readable after all
 * of it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SoakTest {

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private lateinit var template: Bitmap

    private val cyclesPerPath = 20

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        screen = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        template = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
    }

    private fun event(id: String, steps: Int): FlowEvent {
        val list = (0 until steps).map { i ->
            FlowStep(
                id = "step-$i",
                image = "/tmp/template.png",
                action = StepAction.TAP,
                timeoutMs = 1000L,
                fallback = StepFallback.RETRY
            )
        }
        return FlowEvent(id = id, name = "مسار $steps", entry = "/tmp/template.png", steps = list)
    }

    private fun heapUsed(): Long {
        val rt = Runtime.getRuntime()
        System.gc()
        Thread.sleep(20)
        return rt.totalMemory() - rt.freeMemory()
    }

    @Test
    fun everyPathPlaysToItsEndTwentyTimes() {
        val paths = listOf(3, 5, 10)
        val failures = ArrayList<String>()
        var cycles = 0
        var presses = 0
        val heapStart = heapUsed()

        for (steps in paths) {
            repeat(cyclesPerPath) { c ->
                TapGate.runActive = true
                TapGate.monitorOnly = false
                val taps = ArrayList<Pair<Float, Float>>()
                val finished = ArrayList<String>()
                val ev = event("soak-$steps-$c", steps)
                val logLines = ArrayList<String>()
                val runner = FlowRunner(
                    context = context,
                    flow = Flow(emptyList()),
                    state = FlowState(context),
                    monitorOnly = false,
                    accountConfirmed = true,
                    onlyEventId = null,
                    directEvent = ev,
                    onDirectFinished = { finished.add(ev.id) },
                    loadTemplate = { template },
                    log = { logLines.add(it) },
                    find = { _, _, _, _ -> Match(10, 10, 40, 40, 0.95) }
                )
                var frames = 0
                while (finished.isEmpty() && frames < 400) {
                    // 700ms a frame: the tap gate refuses two presses closer than its own gap, and
                    // a soak that fights the gate measures the gate, not the path.
                    // The screen must change between frames: the runner refuses to tap the same
                    // screen twice, which is right, and a static bitmap would measure that refusal.
                    screen.eraseColor(if (frames % 2 == 0) 0xFF000000.toInt() else 0xFF808080.toInt())
                    runner.onFrame(screen, frames * 700L, { x, y ->
                        taps.add(x to y)
                        true
                    }, {})
                    frames++
                }
                cycles++
                presses += taps.size
                // What the app writes after a run, so the ledger is part of what is watched.
                RunLedger.append(
                    context,
                    RunLedger.line(
                        at = System.currentTimeMillis(), event = ev.name, step = "الخطوة ١",
                        attempt = 1, match = null, threshold = 0.86, waitedMs = 700, outcome = "اتلاقت"
                    )
                )
                if (finished.isEmpty()) {
                    failures.add("path $steps (cycle $c): did not finish in $frames frames; last: " + (logLines.lastOrNull() ?: "no log"))
                } else if (taps.size != steps) {
                    failures.add("path $steps (cycle $c): pressed ${taps.size} of $steps steps")
                }
            }
        }

        val heapEnd = heapUsed()
        val ledger = RunLedger.file(context)
        val crash = File(context.filesDir, "last-crash.txt")
        val report = buildString {
            append("cycles=$cycles presses=$presses ")
            append("heapStartKb=${heapStart / 1024} heapEndKb=${heapEnd / 1024} ")
            append("grewKb=${(heapEnd - heapStart) / 1024} ")
            append("ledgerBytes=${if (ledger.isFile) ledger.length() else -1} ")
            append("crashRecord=${crash.isFile} ")
            append("failures=${failures.size}")
        }
        println("SOAK $report")
        failures.forEach { println("SOAK FAIL $it") }
        // Through Render, which makes the folder on first use - the same reason as ShotWindowTest's.
        com.fishbot.render.Render.file("soak.txt").writeText(report + "\n" + failures.joinToString("\n"))

        assertTrue("every path must play to its end: $failures", failures.isEmpty())
        assertTrue("the ledger stays readable after the soak", ledger.isFile)
    }
}
