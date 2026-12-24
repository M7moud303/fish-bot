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

    @Test
    fun aTapOnTheTicketButtonIsRefused() {
        val verdict = TicketRule.decide(listOf(button()), button())
        assertTrue(verdict.refused)
        assertEquals(TicketRule.REASON, verdict.reason)
    }

    @Test
    fun theElementExceptionIsOffSoEvenThreeSlotsInUseAreRefused() {
        // His rule allows the button when three elements are in use, and that exception ships closed:
        // a confident reading of three slots is not enough while the constant is off.
        assertFalse(TicketRule.ELEMENT_EXCEPTION_ENABLED)
        val threeInUse = TicketRule.Slots(used = 3, confident = true)
        assertTrue(TicketRule.decide(listOf(button()), button(), threeInUse).refused)
    }

    @Test
    fun anUnknownReadingRefuses() {
        assertTrue(TicketRule.decide(listOf(button()), button(), TicketRule.Slots.UNKNOWN).refused)
    }

    @Test
    fun aTapSomewhereElseIsAllowed() {
        assertFalse(TicketRule.decide(listOf(button()), other()).refused)
    }

    @Test
    fun aGuardWithNoPictureCannotJudgeAndSaysSo() {
        val verdict = TicketRule.decide(emptyList(), button())
        assertFalse(verdict.refused)
        assertTrue(verdict.reason.contains("مفيش صورة"))
    }

    @Test
    fun aGuardThatCannotReadTheScreenDoesNotTap() {
        // Fail closed: once the button is known, a tap the guard cannot judge does not happen.
        val verdict = TicketRule.decide(listOf(button()), null)
        assertTrue(verdict.refused)
    }

    @Test
    fun onePictureOfTheButtonIsEnough() {
        // The button appears in more than one place and the guard holds one picture of it: the
        // comparison is of the picture, not of where it sits.
        val second = IntArray(size * size) { 60 }
        assertTrue(TicketRule.decide(listOf(other(), button()), button()).refused)
        assertFalse(TicketRule.decide(listOf(other(), button()), second).refused)
    }
}
