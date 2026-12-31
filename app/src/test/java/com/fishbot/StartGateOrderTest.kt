package com.fishbot

import com.fishbot.ui.Gates
import com.fishbot.ui.Gates.StartGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The order the start gates are asked in, as data.
 *
 * It has been wrong twice in one day and both times the same way: a refusal above a gate whose whole job is to be
 * reached by that press. The rows refusal sat above the account gate; the pause sat above the notification route -
 * which opens a screen the button had just promised - and above the safety check, which is the only thing that
 * clears safe mode, so a phone in safe mode could not reach the check the button named. A comment did not stop either
 * one, so the rule is asked of the list.
 */
class StartGateOrderTest {

    @Test
    fun theOrderIsTheOneEveryStartAsksIn() {
        assertEquals(
            listOf(
                StartGate.SERVICE,
                StartGate.OVERLAY_WARNING,
                StartGate.NOTIFICATIONS,
                StartGate.SAFETY,
                StartGate.PAUSED,
                StartGate.BATTERY_WARNING
            ),
            Gates.START_GATE_ORDER
        )
        // The two warnings are last, and they are the only gates that do not refuse.
        assertFalse(Gates.refuses(StartGate.OVERLAY_WARNING))
        assertFalse(Gates.refuses(StartGate.BATTERY_WARNING))
        assertTrue(Gates.refuses(StartGate.SERVICE))
        assertTrue(Gates.refuses(StartGate.NOTIFICATIONS))
        assertTrue(Gates.refuses(StartGate.SAFETY))
        assertTrue(Gates.refuses(StartGate.PAUSED))
        // And the pause is the only refusal that is not a precondition for the gates after it, so it comes after
        // both gates the press must reach.
        val paused = Gates.START_GATE_ORDER.indexOf(StartGate.PAUSED)
        assertTrue(paused > Gates.START_GATE_ORDER.indexOf(StartGate.NOTIFICATIONS))
        assertTrue(paused > Gates.START_GATE_ORDER.indexOf(StartGate.SAFETY))
    }

    @Test
    fun noRefusalSitsAboveAGateThePressMustReach() {
        assertEquals(emptyList<StartGate>(), Gates.orderViolations())
    }

    @Test
    fun theRuleCatchesTheTwoOrdersThatWereShipped() {
        // The pause above the notification route and the safety check - the state that left a phone in safe mode
        // unable to reach the check its button named.
        val pauseFirst = listOf(
            StartGate.SERVICE, StartGate.PAUSED, StartGate.OVERLAY_WARNING,
            StartGate.NOTIFICATIONS, StartGate.SAFETY, StartGate.BATTERY_WARNING
        )
        assertEquals(listOf(StartGate.PAUSED), Gates.orderViolations(pauseFirst))
        // The pause above the notifications alone: a screen the button promised that the press never opened.
        val pauseAboveNotifications = listOf(
            StartGate.SERVICE, StartGate.PAUSED, StartGate.NOTIFICATIONS, StartGate.SAFETY, StartGate.BATTERY_WARNING
        )
        assertTrue(Gates.orderViolations(pauseAboveNotifications).contains(StartGate.PAUSED))
        // A warning above a reachable gate is not a violation: it lets the press through.
        val warningFirst = listOf(
            StartGate.OVERLAY_WARNING, StartGate.SERVICE, StartGate.NOTIFICATIONS, StartGate.SAFETY, StartGate.PAUSED
        )
        assertEquals(emptyList<StartGate>(), Gates.orderViolations(warningFirst))
    }
}
