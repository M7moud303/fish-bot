package com.fishbot

import com.fishbot.record.CandidateAge
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When a failed-frame candidate stops being worth offering.
 *
 * The candidate is a crop of the frame a step failed on, and the row card offers it as the step's new
 * picture. Kept past the point where the game still draws that screen, it becomes a picture of a screen
 * that is gone, accepted because the app offered it - and the row then fails for a reason the app made.
 */
class CandidateAgeTest {

    private val day = 24L * 60L * 60L * 1000L
    private val now = 1_800_000_000_000L

    @Test
    fun aCandidateFromYesterdayIsStillOffered() {
        assertTrue(CandidateAge.keep(at = now - day, now = now))
        assertTrue(CandidateAge.keep(at = now - 6 * day, now = now))
    }

    @Test
    fun aCandidatePastTheKeepIsNot() {
        assertFalse(CandidateAge.keep(at = now - 8 * day, now = now))
        assertFalse(CandidateAge.keep(at = now - 400 * day, now = now))
    }

    @Test
    fun aCandidateWithNoTimeIsNotOfferedEither() {
        // This build did not write it, or the time was lost: a year old and a day old look the same.
        assertFalse(CandidateAge.keep(at = 0L, now = now))
        assertFalse(CandidateAge.keep(at = -1L, now = now))
    }

    @Test
    fun theEdgeIsTheSeventhDay() {
        assertTrue(CandidateAge.keep(at = now - CandidateAge.KEEP_DAYS * day, now = now))
        assertFalse(CandidateAge.keep(at = now - CandidateAge.KEEP_DAYS * day - 1L, now = now))
    }
}
