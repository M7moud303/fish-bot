package com.fishbot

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
 * That left the one property the gold guard exists for unproven - that a refusal means no gesture
 * leaves - resting on someone reading the code and believing it. These tests call the real tap. The
 * refusal path returns before any gesture is built, so nothing has to be dispatched to prove that
 * nothing was dispatched.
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
        TapGate.clearGuardForTest()
        TapGate.lastDispatchAt = 0L
        dispatchedBefore = TapGate.dispatched
        safetyLogFile().delete()
    }

    @After
    fun tearDown() {
        TapGate.clearGuardForTest()
        TapGate.close("test done")
        safetyLogFile().delete()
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
