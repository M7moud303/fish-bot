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
import com.fishbot.record.RunLedger
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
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
 * A call is written down as a call.
 *
 * The run already waits instead of failing when the game is not the app in front - but nothing was
 * written, so a run that waited three minutes and a run whose steps were slow read the same in the
 * ledger, and the step got the blame for a phone call. One line when the wait starts, one when it ends,
 * and neither of them a miss.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InterruptionLineTest {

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
        ForegroundApp.set(AutoRecord.gamePackage(context).ifEmpty { GAME })
        RunLedger.file(context).delete()
    }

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
                    timeoutMs = 1_000L, fallback = StepFallback.STOP
                )
            )
        ),
        onDirectFinished = {},
        loadTemplate = { Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888) },
        log = {},
        find = { _, _, _, _ -> null }
    )

    private fun ledgerLines(): List<String> {
        var spins = 0
        while (RunLedger.pending() > 0 && spins++ < 200) Thread.sleep(5)
        return RunLedger.read(context, 200)
    }

    @Test
    fun aCallIsOnePauseLineAndOneResumeLine() {
        val run = runner()
        run.onFrame(screen, 1_000L, { _, _ -> true }, {})
        assertTrue("precondition: the run is playing", !run.isSuspended)

        // The phone rings, and stays ringing past the step's own timeout several times over.
        ForegroundApp.set(OTHER)
        var now = 1_000L
        repeat(4) {
            now += 1_500L
            run.onFrame(screen, now, { _, _ -> true }, {})
        }
        assertTrue("the run is waiting, not failing", run.isSuspended)
        assertEquals("nothing was charged to the event", "", TapGate.stopReason)

        val paused = ledgerLines().filter { it.contains("run=pause ") }
        assertEquals("one line for the wait, not one per frame", 1, paused.size)
        assertTrue("and it names the app that took the screen", paused[0].contains("app=$OTHER"))
        assertTrue("the report can date it: t= opens the line", paused[0].startsWith("t="))
        assertTrue("and place it on an account", paused[0].contains("acct="))
        assertTrue("and the step that was waiting", paused[0].contains("step=step-0"))

        // The game comes back.
        ForegroundApp.set(GAME)
        run.onFrame(screen, now + 1_500L, { _, _ -> true }, {})
        assertFalse("playing again", run.isSuspended)

        val resumed = ledgerLines().filter { it.contains("run=resume ") }
        assertEquals("one line for coming back", 1, resumed.size)
        assertTrue("with how long it was away", resumed[0].contains("after="))
        assertTrue(
            "a pause and a resume are never written as a miss",
            ledgerLines().none { it.contains("outcome=timeout") || it.contains("outcome=miss") }
        )
    }

    @Test
    fun aLateFrameIsNotAnInterruption() {
        val run = runner()
        run.onFrame(screen, 1_000L, { _, _ -> true }, {})

        // The capture was away for four seconds, but the game is still the app in front: that is the
        // capture's own gap, not him leaving, and writing it as a call would be a lie about a phone
        // call that never happened.
        run.onFrame(screen, 5_000L, { _, _ -> true }, {})

        assertTrue("the run waits", run.isSuspended)
        assertTrue(
            "and nothing is written about an interruption",
            ledgerLines().none { it.contains("run=pause ") }
        )
    }
}
