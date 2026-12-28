package com.fishbot

import com.fishbot.record.AnchorReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The three readings of a press's still area: not measured, measured and still, measured and moving.
 */
class AnchorReadingTest {

    private val min = 0.45f

    @Test
    fun theFirstPressOfASessionIsNotMeasured() {
        assertEquals(-1f, AnchorReading.stable(null), 0f)
        assertFalse("nothing was measured, so nothing is claimed", AnchorReading.fragile(AnchorReading.UNMEASURED, min))
        assertEquals(
            "الجزء الثابت: ماتقاسش — أول ضغطة في التسجيل",
            AnchorReading.note(AnchorReading.UNMEASURED, min, weakProof = false, presses = 1)
        )
    }

    @Test
    fun aStillPressSaysSo() {
        val share = AnchorReading.stable(0.92f)
        assertEquals(0.92f, share, 0f)
        assertFalse(AnchorReading.fragile(share, min))
        assertEquals("الجزء الثابت: الصورة كلها تقريبًا", AnchorReading.note(share, min, false, 1))
    }

    @Test
    fun aMovingPressIsFragile() {
        val share = AnchorReading.stable(0.30f)
        assertTrue(AnchorReading.fragile(share, min))
        assertEquals("الجزء اللي دُس عليه بيتغير — خطوة هشة", AnchorReading.note(share, min, false, 1))
    }

    @Test
    fun aWeakProofIsSaidBeforeTheStillArea() {
        assertEquals(
            "الصورة دي مش لاقية نفسها على الشاشة اللي اتعلّمت منها — علّم الخطوة تاني",
            AnchorReading.note(0.70f, min, weakProof = true, presses = 1)
        )
    }
}
