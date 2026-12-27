package com.fishbot

import com.fishbot.record.SearchBudget
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How much of the search one frame is worth.
 *
 * The size guesses are five extra walks of the screen per frame, and a picture taught on this phone is
 * found at its own size. They are made on the first look of a step, every fourth look after it, and on
 * every look once half the step's time is gone - so a phone that needs another size cannot time out on
 * a step it could have found.
 */
class SearchBudgetTest {

    @Test
    fun theFirstLookOfAStepTriesEverySize() {
        // A step that works must never be delayed by a frame that happened to be a cheap one.
        assertTrue(SearchBudget.fullSearch(stepFrames = 0, elapsedMs = 0, timeoutMs = 12_000))
        assertTrue(SearchBudget.fullSearch(stepFrames = 1, elapsedMs = 200, timeoutMs = 12_000))
    }

    @Test
    fun theLooksBetweenAreCheap() {
        assertFalse(SearchBudget.fullSearch(stepFrames = 2, elapsedMs = 400, timeoutMs = 12_000))
        assertFalse(SearchBudget.fullSearch(stepFrames = 3, elapsedMs = 600, timeoutMs = 12_000))
    }

    @Test
    fun everyFourthLookIsFull() {
        assertTrue(SearchBudget.fullSearch(stepFrames = 4, elapsedMs = 800, timeoutMs = 12_000))
        assertTrue(SearchBudget.fullSearch(stepFrames = 8, elapsedMs = 1_600, timeoutMs = 12_000))
        assertTrue(SearchBudget.fullSearch(stepFrames = 12, elapsedMs = 2_400, timeoutMs = 12_000))
    }

    @Test
    fun halfTheTimeGoneMeansEveryLookIsFull() {
        // 12 second timeout: from 6 seconds on, every frame searches every size.
        assertFalse(SearchBudget.fullSearch(stepFrames = 5, elapsedMs = 5_999, timeoutMs = 12_000))
        assertTrue(SearchBudget.fullSearch(stepFrames = 5, elapsedMs = 6_000, timeoutMs = 12_000))
        assertTrue(SearchBudget.fullSearch(stepFrames = 6, elapsedMs = 8_000, timeoutMs = 12_000))
    }

    @Test
    fun aStepThatIsCheapForeverStillSearchesEverySizeSometimes() {
        // The count is the step's own, so a long wait cannot end up cheap on every single frame: at
        // least one look in four is full, and every look is full after half the timeout.
        var full = 0
        for (frame in 1..40) {
            if (SearchBudget.fullSearch(frame, elapsedMs = frame * 100L, timeoutMs = 60_000)) full++
        }
        assertTrue("only $full of 40 looks were full", full >= 10)
    }
}
