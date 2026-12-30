package com.fishbot

import com.fishbot.capture.CaptureService
import com.fishbot.capture.FishAccessibilityService
import com.fishbot.capture.dispatchRefusedLine
import com.fishbot.safety.TapGate

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAccessibilityService

/**
 * The press Android would not take.
 *
 * The one press in the app that used to leave nothing behind: dispatchGesture answers false when it
 * will not take the gesture, no callback follows, and the "gesture:" line written just before it reads
 * as a press that left. So this is the branch that decides whether the run's own count means what it
 * says - and until now no test touched it, because the way to make Android say no is a seam on the
 * shadow that nothing in the suite used: ShadowAccessibilityService.setCanDispatchGestures(false).
 *
 * The three things asserted here are the three the branch is for: nothing is counted as having left,
 * the caller is told because no callback will ever come, and the refusal is written down.
 */
@RunWith(RobolectricTestRunner::class)
class DispatchNotTakenTest {

    private lateinit var context: Context
    private lateinit var service: FishAccessibilityService

    /** The count is process-wide and another class may have moved it: every assertion is a delta. */
    private var dispatchedBefore = 0

    private fun safetyLogFile() = java.io.File(context.filesDir, "safety.log")

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        service = Robolectric.buildService(FishAccessibilityService::class.java).create().get()
        // A live run with nothing above the guard objecting: what is being tested is the last line,
        // the platform's own answer, and not one of the refusals in front of it.
        TapGate.monitorOnly = false
        TapGate.runActive = true
        CaptureService.setAutopilot(true)
        TapGate.clearGuardForTest()
        TapGate.lastDispatchAt = 0L
        dispatchedBefore = TapGate.dispatched
        safetyLogFile().delete()
    }

    @After
    fun tearDown() {
        TapGate.clearGuardForTest()
        TapGate.close("test done")
        CaptureService.setAutopilot(false)
        safetyLogFile().delete()
    }

    private fun refuseEveryGesture() {
        val shadow = Shadow.extract(service) as ShadowAccessibilityService
        shadow.setCanDispatchGestures(false)
    }

    @Test
    fun aGestureAndroidWillNotTakeIsNotCountedAsOneThatLeft() {
        refuseEveryGesture()
        TapGate.guardCleared(100f, 200f)

        val taken = service.tap(100f, 200f)

        assertFalse("the tap answers what Android answered", taken)
        assertEquals("nothing left, so nothing is counted", dispatchedBefore, TapGate.dispatched)
    }

    @Test
    fun theCallerIsToldBecauseNoCallbackWillCome() {
        refuseEveryGesture()
        TapGate.guardCleared(100f, 200f)
        val answers = ArrayList<Boolean>()

        service.tap(100f, 200f, callback = { answers.add(it) })

        assertEquals("one answer, and it is Android's", listOf(false), answers)
    }

    @Test
    fun aPressThatNeverLeftDoesNotStampOne() {
        refuseEveryGesture()
        TapGate.guardCleared(100f, 200f)
        TapGate.lastDispatchAt = 0L

        service.tap(100f, 200f)

        // The stamp is the app's own claim that a press went out: the rate limit reads it to hold the
        // next press back, and the idle check reads it to tell the app's press from a quiet screen.
        assertEquals("a gesture Android refused must not claim a press went out", 0L, TapGate.lastDispatchAt)
    }

    @Test
    fun theRefusalCarriesItsOwnWord() {
        refuseEveryGesture()
        TapGate.guardCleared(100f, 200f)

        service.tap(100f, 200f)

        // Without a word of its own this reached the runner as an empty refusal, which is the same
        // reading as a press nothing refused - and the run stopped with the sentence that blames the app.
        assertEquals(TapGate.NOT_TAKEN, TapGate.lastTapRefusal)
    }

    @Test
    fun theRefusalIsWrittenDown() {
        refuseEveryGesture()
        TapGate.guardCleared(100f, 200f)

        service.tap(100f, 200f)

        val log = safetyLogFile().readText()
        assertTrue(
            "the press that left no record now has one: $log",
            log.contains(dispatchRefusedLine(100, 200))
        )
    }

    @Test
    fun aPressThatNeverLeftDoesNotMarkTheNextOne() {
        refuseEveryGesture()
        // Set the way the gesture path sets it, when the bubble had to move out of the press's way.
        TapGate.notePressMovedOurWindow()
        TapGate.guardCleared(100f, 200f)

        service.tap(100f, 200f)

        assertFalse(
            "the flag belongs to a press that executed; left standing it marks the next one unchecked",
            TapGate.takePressMovedOurWindow()
        )
    }
}
