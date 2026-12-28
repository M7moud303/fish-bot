package com.fishbot

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.capture.CaptureService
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
 * Memory pressure is answered by letting the run's pictures go, not by ending the run.
 *
 * A run holds decoded step pictures and four slot pictures for its whole length, and on a hot phone the
 * system says so. The service used to answer a shortage with `System.gc()` and `stopSelf()`, which ended a
 * run that was otherwise fine and left the record looking like something else stopped it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MemoryTrimTest {

    private companion object {
        const val GAME = "com.game.underwater"
    }

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private var loads = 0

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        screen = Bitmap.createBitmap(540, 1200, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        TapGate.stopReason = ""
        AutoRecord.setGamePackage(context, GAME)
        ForegroundApp.set(AutoRecord.gamePackage(context).ifEmpty { GAME })
        RunLedger.file(context).delete()
        loads = 0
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
                    timeoutMs = 60_000L, fallback = StepFallback.STOP
                )
            )
        ),
        onDirectFinished = {},
        loadTemplate = {
            loads++
            Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        },
        log = {},
        // Nothing matches, so the step stays and is looked at again frame after frame: that is what makes
        // the decode count readable.
        find = { _, _, _, _ -> null }
    )

    @Test
    fun theStepPictureIsDecodedOnceAndAgainOnlyAfterItIsLetGo() {
        val run = runner()
        run.onFrame(screen, 1_000L, { _, _ -> true }, {}, frameAtMs = 1_000L)
        run.onFrame(screen, 1_100L, { _, _ -> true }, {}, frameAtMs = 1_100L)
        assertEquals("two looks at one step, one decode", 1, loads)

        run.releaseTemplates()
        run.onFrame(screen, 1_200L, { _, _ -> true }, {}, frameAtMs = 1_200L)
        assertEquals("after letting go, the next look decodes it again", 2, loads)
    }

    @Test
    fun theTrimLevelsThatMeanThisProcessAreTheTwoRunningOnes() {
        assertTrue(
            "running low is this process",
            CaptureService.trimMeansPressure(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        )
        assertTrue(
            "running critical is this process",
            CaptureService.trimMeansPressure(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        )
        assertFalse(
            "a background trim is about other apps",
            CaptureService.trimMeansPressure(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        )
        assertFalse(
            "and so is the complete background level",
            CaptureService.trimMeansPressure(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        )
    }

    @Test
    fun aSecondShortageWhileTheCachesAreStillEmptyIsTheEndOfIt() {
        // Not a timer: the release empties the template bitmaps and the next look decodes them again, so
        // a window measured in seconds caught the rebuild it had caused. The state is what answers it.
        assertFalse(
            "the first shortage is answered by letting go",
            CaptureService.nothingLeftToFree(cachesStillEmpty = false)
        )
        assertTrue(
            "one arriving while they are still empty has nothing left to free",
            CaptureService.nothingLeftToFree(cachesStillEmpty = true)
        )
        assertFalse(
            "and once a frame got through, the next shortage is answered the same way as the first",
            CaptureService.nothingLeftToFree(cachesStillEmpty = false)
        )
    }

    @Test
    fun theSkippedFrameIsWrittenWhereALaterFailureIsRead() {
        // A run that later misses a step must have this in its record: a step that missed while frames
        // were being skipped for want of memory is not a step that broke.
        assertEquals(
            "run=memory at=5000 why=frame",
            RunLedger.memoryLine(5_000L, "frame")
        )
        assertTrue(RunLedger.memoryShort(context, 5_000L, "frame"))
        var spins = 0
        while (RunLedger.pending() > 0 && spins++ < 200) Thread.sleep(5)
        assertTrue(
            "and it lands in the same file as the presses",
            RunLedger.read(context, 50).any { it == "run=memory at=5000 why=frame" }
        )
    }
}
