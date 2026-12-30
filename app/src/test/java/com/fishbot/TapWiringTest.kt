package com.fishbot

import com.fishbot.capture.CaptureService
import com.fishbot.capture.FishAccessibilityService
import com.fishbot.safety.SafetyLog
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

/**
 * The wiring, not the decision.
 *
 * TicketRuleTest proves what the guard decides. GuardClearanceTest proves how long and how far a
 * clearance is good for. Neither of them touches the tap itself, and SafetyTest cannot: its tap
 * lambda is the test's own counter, so the real FishAccessibilityService.tap is never called there.
 *
 * These tests call the real tap and the real swipe and ask TapGate.dispatched - the count at the one
 * dispatch site, immediately before Android is handed the gesture - whether anything left. That
 * count is what makes this a test of the wire rather than of the reading: it used to be moved by
 * TapGate.allowWhy, which the service's tap never calls, so every assertion below was asking a
 * counter this path could not move. A refusal is proved to leave nothing; the allowed case is proved
 * to leave exactly one.
 *
 * What is not asserted here is the platform's own dispatchGesture call, which is the one line left
 * after the verdict - not because Robolectric cannot answer it, but because this class is about the
 * refusals in front of it. Robolectric's own shadow answers true and records the gesture, and it can
 * be told to answer false; the press Android refuses is DispatchNotTakenTest, which is the branch that
 * answer feeds. (This paragraph used to say the call returns false here, which was wrong - a reader
 * who believed it would have taken the count above for the last word the app has.)
 */
@RunWith(RobolectricTestRunner::class)
class TapWiringTest {

    private lateinit var context: Context
    private lateinit var service: FishAccessibilityService

    /**
     * The dispatch counter is process-wide and another test class may already have moved it, so
     * every assertion below is a delta from here. What is being proved is that this tap moved it by
     * zero, not that nothing has ever been dispatched in this JVM.
     */
    private var dispatchedBefore = 0

    /** SafetyLog keeps one plain file in the app's folder; this is its name, not a second copy. */
    private fun safetyLogFile() = java.io.File(context.filesDir, "safety.log")

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        service = Robolectric.buildService(FishAccessibilityService::class.java).create().get()
        // A live run with nothing above the guard objecting: the gate is open, the run is on, and
        // the only thing that can stop the press from here is the guard's own clearance.
        TapGate.monitorOnly = false
        TapGate.runActive = true
        // Set, not assumed: this class is now the one place in the suite that turns the autopilot
        // switch on, and a test that reads it as off must not depend on which test ran before it.
        CaptureService.setAutopilot(false)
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

    /**
     * The other half of the wire: a press nothing objects to must actually leave.
     *
     * Without this the suite could pass with the tap refusing everything, which is the same silence
     * as dispatching on a refusal and would take the app away from him just as completely. The tap's
     * own boolean is not asserted here: it is the platform call's answer, and this class is about the
     * refusals in front of it. Robolectric's shadow answers true and records the gesture, so the count
     * is still the app's own answer - and the false answer is DispatchNotTakenTest's.
     */
    @Test
    fun aPressNothingObjectsToLeaves() {
        TapGate.guardCleared(100f, 200f)
        CaptureService.setAutopilot(true)

        service.tap(100f, 200f)

        assertEquals(
            "a cleared press with nothing else refusing must dispatch exactly one gesture",
            dispatchedBefore + 1,
            TapGate.dispatched
        )
        assertEquals("and it is not a refusal", "", TapGate.lastTapRefusal)
    }

    /**
     * The autopilot switch refused in silence until the verdict named it: it returned false without a
     * word, so a run that stopped there looked like a run that simply did nothing.
     */
    @Test
    fun theAutopilotSwitchRefusesAndSaysSo() {
        TapGate.guardCleared(100f, 200f)
        CaptureService.setAutopilot(false)

        assertFalse("with autopilot off, nothing may be dispatched", service.tap(100f, 200f))
        assertEquals(dispatchedBefore, TapGate.dispatched)
        assertEquals("autopilot", TapGate.lastTapRefusal)
        assertTrue(
            "the reason must be written down",
            SafetyLog.read(context).contains("autopilot is off")
        )
    }

    /** A swipe has no ticket clearance to show, and is judged by the same rule anyway. */
    @Test
    fun aSwipeIsJudgedByTheSameRule() {
        CaptureService.setAutopilot(false)

        assertFalse("a swipe with autopilot off must not leave", service.swipe(10f, 10f, 90f, 90f))
        assertEquals(dispatchedBefore, TapGate.dispatched)
        assertEquals("autopilot", TapGate.lastTapRefusal)
    }

    @Test
    fun aTapTheGuardDidNotClearDoesNotLeave() {
        val left = service.tap(100f, 200f)

        assertFalse("a press with no clearance must not leave the app", left)
        assertEquals("no gesture may be dispatched", dispatchedBefore, TapGate.dispatched)
        assertEquals("the refusal must be recorded as the guard's", "ticket", TapGate.lastTapRefusal)
        assertTrue(
            "the refusal must be written down where the phone can be asked why",
            SafetyLog.read(context).contains("the ticket guard did not clear this press")
        )
    }

    @Test
    fun thePressTheGuardClearedIsNotRefusedAsATicketPress() {
        TapGate.guardCleared(100f, 200f)

        service.tap(100f, 200f)

        assertFalse(
            "a cleared press must not be refused by the guard",
            TapGate.refusedForTicket()
        )
        assertEquals(
            "and with the autopilot off, still nothing may be dispatched",
            dispatchedBefore,
            TapGate.dispatched
        )
    }

    @Test
    fun aClearanceSomewhereElseDoesNotCoverThisPress() {
        TapGate.guardCleared(100f, 200f)

        assertFalse("a clearance 500px away is not a clearance here", service.tap(600f, 200f))
        assertEquals(dispatchedBefore, TapGate.dispatched)
        assertEquals("ticket", TapGate.lastTapRefusal)
    }

    @Test
    fun anExpiredClearanceDoesNotCoverThisPress() {
        TapGate.guardCleared(100f, 200f, now = System.currentTimeMillis() - 10_000L)

        assertFalse("a ten second old clearance is not a clearance", service.tap(100f, 200f))
        assertEquals(dispatchedBefore, TapGate.dispatched)
        assertEquals("ticket", TapGate.lastTapRefusal)
    }

    @Test
    fun monitorModeRefusesBeforeTheGuardAndIsNotBlamedOnIt() {
        TapGate.monitorOnly = true
        TapGate.guardCleared(100f, 200f)

        assertFalse("monitor mode must refuse the press", service.tap(100f, 200f))
        assertEquals(dispatchedBefore, TapGate.dispatched)
        assertFalse(
            "a monitor refusal is not a ticket refusal, and must not be counted as one",
            TapGate.refusedForTicket()
        )
    }
}
