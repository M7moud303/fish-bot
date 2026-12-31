package com.fishbot

import com.fishbot.record.LedgerShare
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The mark that says which step a run stopped at, on the row line of the report.
 *
 * The card has printed it since it had a stop sentence; the file he sends did not, and the sentences from
 * StopWhy are generic by design - «الخطوة مش ظهرت في وقتها» names no step, so the one reader who has to open
 * the step to repair it could not tell which one. The two ways this goes wrong are both held here: a run that
 * never stopped must carry no mark, and a mark must never print 0.
 */
class LedgerStopStepTest {

    @Test
    fun aStopCarriesTheStepAndTheCount() {
        assertEquals(" · وقف عند الخطوة 3 من 7", LedgerShare.stopMark(3, 7))
    }

    @Test
    fun noRecordedStopPrintsNothingRatherThanZero() {
        // 0 is "no stop recorded", and «وقف عند الخطوة 0» reads as the first step.
        assertEquals("", LedgerShare.stopMark(0, 7))
        assertEquals("", LedgerShare.stopMark(-1, 7))
    }

    @Test
    fun aStepWithoutATotalIsStillOneNumber() {
        // A row whose path count was never written says the step alone: «من» with nothing after it is a
        // sentence cut in half.
        assertEquals(" · وقف عند الخطوة 3", LedgerShare.stopMark(3, 0))
    }
}
