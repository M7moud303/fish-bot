package com.fishbot

import com.fishbot.record.SizeChoice
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A step that knows the size its picture was cut at is not guessed at again - but only a hit at that
 * size earns it. A hit from one of the guesses is the opposite evidence, and it is the case where the
 * guesses must keep running.
 */
class SizeChoiceTest {

    @Test
    fun aHitAtTheRecordedSizeCounts() {
        assertTrue(SizeChoice.foundAtRecorded(recorded = 2f, winner = 2f))
        assertTrue(SizeChoice.foundAtRecorded(recorded = 2f, winner = 2.005f))
    }

    @Test
    fun aHitFromAGuessDoesNotCount() {
        // The picture was found at half the recorded size: the recorded size is wrong, so the
        // guesses are what is working and they must keep running.
        assertFalse(SizeChoice.foundAtRecorded(recorded = 2f, winner = 1f))
        assertFalse(SizeChoice.foundAtRecorded(recorded = 2f, winner = 0.5f))
        assertFalse(SizeChoice.foundAtRecorded(recorded = 1f, winner = 2f))
    }

    @Test
    fun aStepWithNoRecordedSizeNeverCountsAsFoundAtIt() {
        assertFalse(SizeChoice.foundAtRecorded(recorded = 0f, winner = 1f))
        assertFalse(SizeChoice.foundAtRecorded(recorded = 0f, winner = 0f))
        assertFalse(SizeChoice.foundAtRecorded(recorded = 1f, winner = 0f))
    }

    @Test
    fun aStepItsRecordedSizeHasFoundIsNotGuessedAt() {
        assertFalse(SizeChoice.fullSearch(recordedSizeFound = true, stepFrames = 1, elapsedMs = 0, timeoutMs = 12_000))
        assertFalse(SizeChoice.fullSearch(recordedSizeFound = true, stepFrames = 4, elapsedMs = 800, timeoutMs = 12_000))
        // Even after half the timeout: the picture is where the recorded size says it is.
        assertFalse(SizeChoice.fullSearch(recordedSizeFound = true, stepFrames = 9, elapsedMs = 9_000, timeoutMs = 12_000))
    }

    @Test
    fun everyOtherStepKeepsTheOrdinaryBudget() {
        // A wrong recorded size still gets the guesses - on the first look, every fourth after it,
        // and every look once half the time is gone - so it does not pay seven sizes every frame.
        assertTrue(SizeChoice.fullSearch(false, stepFrames = 1, elapsedMs = 0, timeoutMs = 12_000))
        assertFalse(SizeChoice.fullSearch(false, stepFrames = 2, elapsedMs = 200, timeoutMs = 12_000))
        assertTrue(SizeChoice.fullSearch(false, stepFrames = 4, elapsedMs = 600, timeoutMs = 12_000))
        assertTrue(SizeChoice.fullSearch(false, stepFrames = 7, elapsedMs = 6_000, timeoutMs = 12_000))
    }
}
