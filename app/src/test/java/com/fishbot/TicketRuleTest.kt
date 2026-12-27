package com.fishbot

import com.fishbot.record.StepVerify
import com.fishbot.safety.TicketRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The gold-ticket rule. He set it above every other rule in the app, and it used to hold only
 * because a tap lands where a taught picture was matched. These tests are about the guard that makes
 * it true on purpose: a picture of the button that no flow can reach, and a refusal that does not
 * care who started the run.
 */
class TicketRuleTest {

    private val size = StepVerify.SIZE

    private fun button(): IntArray = IntArray(size * size) { i -> 40 + (i % size) * 2 }

    private fun other(): IntArray = IntArray(size * size) { i -> 200 - (i % size) * 2 }

    private val atTheButton = TicketRule.Look.BUTTON
    private val somewhereElse = TicketRule.Look.NOT_BUTTON

    @Test
    fun aTapOnTheTicketButtonIsRefused() {
        val verdict = TicketRule.decide(listOf(button()), atTheButton)
        assertTrue(verdict.refused)
        assertEquals(TicketRule.REASON, verdict.reason)
    }

    @Test
    fun theElementExceptionIsOffSoEvenThreeSlotsInUseAreRefused() {
        // His rule allows the button when three elements are in use, and that exception ships closed.
        // A confident reading of three slots is not enough on its own: the switch he would have to
        // turn on does not exist in the settings page yet, so this is the state of the app.
        val threeInUse = TicketRule.Slots(used = 3, confident = true)
        assertTrue(TicketRule.decide(listOf(button()), atTheButton, threeInUse).refused)
    }


    // The guard's own file, as four states instead of one empty list. Deleting or corrupting
    // ticketguard.json used to switch the guard off silently, because "no pictures" is the case
    // that allows a press.

    @Test
    fun aGuardWhoseFileWillNotParseRefusesEveryPress() {
        val verdict = TicketRule.decide(
            emptyList(),
            TicketRule.Look.NOT_BUTTON,
            store = TicketRule.Store.UNREADABLE
        )
        assertTrue(verdict.refused)
        assertEquals(TicketRule.REASON_UNREADABLE, verdict.reason)
    }

    @Test
    fun aGuardWhosePicturesAreGoneRefusesEveryPress() {
        val verdict = TicketRule.decide(
            emptyList(),
            TicketRule.Look.NOT_BUTTON,
            store = TicketRule.Store.GONE
        )
        assertTrue(verdict.refused)
        assertEquals(TicketRule.REASON_GONE, verdict.reason)
    }

    @Test
    fun aFirstRunIsStillAllowedThrough() {
        // Nothing has been seeded: refusing everything here would take the app away from him before
        // it ever had a chance to seed the pictures that ship with it.
        val verdict = TicketRule.decide(
            emptyList(),
            TicketRule.Look.NOT_SEEN,
            store = TicketRule.Store.NEVER_SEEDED
        )
        assertFalse(verdict.refused)
    }

    @Test
    fun picturesOnDiskThatCannotBeReadAreRefusedNotIgnored() {
        // READY with nothing decoded: the guard holds pictures and cannot see them. That is blind,
        // and it used to be allowed as if it held nothing at all.
        val verdict = TicketRule.decide(emptyList(), TicketRule.Look.NOT_SEEN, store = TicketRule.Store.READY)
        assertTrue(verdict.refused)
        assertEquals(TicketRule.REASON_BLIND, verdict.reason)
    }

    @Test
    fun aBrokenGuardRefusesEvenWhenThePressIsSomewhereElse() {
        // The state decides before the screen does: a guard that cannot read itself cannot certify
        // anything, whatever the screen happens to show.
        for (state in listOf(TicketRule.Store.UNREADABLE, TicketRule.Store.GONE)) {
            assertTrue(TicketRule.decide(listOf(button()), somewhereElse, store = state).refused)
            assertTrue(TicketRule.decide(listOf(button()), atTheButton, store = state).refused)
        }
    }

    @Test
    fun aReadyGuardStillAllowsAPressSomewhereElse() {
        // The four states must not turn a working guard into one that refuses everything.
        assertFalse(TicketRule.decide(listOf(button()), somewhereElse, store = TicketRule.Store.READY).refused)
    }


    @Test
    fun hisSwitchAloneIsNotEnough() {
        // He can turn the exception on; a reading that is not confident still refuses, and so does a
        // confident reading of two slots. The switch offers the exception, the screen earns it.
        assertTrue(TicketRule.decide(listOf(button()), atTheButton, TicketRule.Slots.UNKNOWN, exception = true).refused)
        assertTrue(
            TicketRule.decide(listOf(button()), atTheButton, TicketRule.Slots(used = 2, confident = true), exception = true).refused
        )
        assertTrue(
            TicketRule.decide(listOf(button()), atTheButton, TicketRule.Slots(used = 3, confident = false), exception = true).refused
        )
    }

    @Test
    fun threeConfidentSlotsAndHisSwitchAllowIt() {
        val allowed = TicketRule.decide(
            listOf(button()),
            atTheButton,
            TicketRule.Slots(used = 3, confident = true),
            exception = true
        )
        assertFalse(allowed.refused)
    }

    @Test
    fun theStoredSwitchNeedsBothHalves() {
        // The key in the file is not his decision. Only the switch he flips writes the marker, so a
        // hand-edited config, a restored backup, or a build that wrote the key without asking reads
        // as off.
        assertFalse(TicketRule.armed(keySet = true, heSetIt = false))
        assertFalse(TicketRule.armed(keySet = false, heSetIt = true))
        assertFalse(TicketRule.armed(keySet = false, heSetIt = false))
        assertTrue(TicketRule.armed(keySet = true, heSetIt = true))
    }

    @Test
    fun anUnknownReadingRefuses() {
        assertTrue(TicketRule.decide(listOf(button()), atTheButton, TicketRule.Slots.UNKNOWN).refused)
    }

    @Test
    fun aButtonOnScreenBesideAPressSomewhereElseIsAllowed() {
        // The button can be on the screen while the bot presses something else. The guard refuses
        // the press, not the screen.
        assertFalse(TicketRule.decide(listOf(button()), somewhereElse).refused)
    }

    @Test
    fun aTapSomewhereElseIsAllowed() {
        assertFalse(TicketRule.decide(listOf(button()), somewhereElse).refused)
    }

    @Test
    fun aGuardHoldingPicturesItCannotReadIsBlindNotEmpty() {
        // It used to allow, because "nothing to guard" and "cannot read what it holds" were the same
        // empty list, and the empty list is the case that allows a press. Only a first run is
        // allowed through now (see aFirstRunIsStillAllowedThrough); a guard with pictures on disk it
        // cannot read refuses.
        val verdict = TicketRule.decide(emptyList(), atTheButton)
        assertTrue(verdict.refused)
        assertEquals(TicketRule.REASON_BLIND, verdict.reason)
    }

    @Test
    fun aGuardThatCannotReadTheScreenDoesNotTap() {
        // Fail closed: once the button is known, a tap the guard cannot judge does not happen.
        val verdict = TicketRule.decide(listOf(button()), TicketRule.Look.NOT_SEEN)
        assertTrue(verdict.refused)
    }

    @Test
    fun onePictureOfTheButtonIsEnough() {
        // The button appears in more than one place and the guard holds one picture of it: the
        // comparison is of the picture, not of where it sits.
        assertTrue(TicketRule.decide(listOf(other(), button()), atTheButton).refused)
        assertFalse(TicketRule.decide(listOf(other(), button()), somewhereElse).refused)
    }

    @Test
    fun aShadowIsTheButtonAndAnotherHueIsNot() {
        // The guard's colour reading, and its asymmetry: where it cannot tell, it refuses. The floor is
        // 80, above the 38.2 a copy at 70% brightness measures and well under the 153.2 a change of hue
        // measures - both measured on the fixtures in MatcherAmbiguityTest.
        assertTrue("the same colour", TicketRule.sameColour(0.0))
        assertTrue("a shadow, or a panel over it", TicketRule.sameColour(38.2))
        assertTrue("the floor itself", TicketRule.sameColour(80.0))
        assertFalse("another hue", TicketRule.sameColour(153.2))
        assertFalse("and anything past the floor", TicketRule.sameColour(80.1))
        assertFalse("a colour that could not be read refuses the press", TicketRule.sameColour(-1.0))
    }
}
