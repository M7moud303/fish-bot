package com.fishbot

import com.fishbot.record.AnchorReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
        // The share and the bar it came in under, both on the line: «هشة» is a word he has to guess
        // at, and a step kept at 30% of a picture is a step that misses on a run.
        assertEquals(
            "الجزء الثابت 30% من الصورة — أقل من 45%، يعني الخطوة دي مش هتتعرف في التشغيل. " +
                "علّمها تاني واللعبة واقفة",
            AnchorReading.note(share, min, false, 1)
        )
    }

    @Test
    fun aWeakProofIsSaidBeforeTheStillArea() {
        assertEquals(
            "الصورة دي مش لاقية نفسها على الشاشة اللي اتعلّمت منها — علّم الخطوة تاني",
            AnchorReading.note(0.70f, min, weakProof = true, presses = 1)
        )
    }

    @Test
    fun aCropTheBubbleSatOverSaysSoAndIsNotAClaimThatItMoves() {
        // The two unmeasured cases ask him to do different things: the first press of a session has
        // nothing to compare against, and a crop the app's own bubble sat over was never looked at.
        val first = AnchorReading.note(
            AnchorReading.UNMEASURED, 0.45f, weakProof = false, presses = 1,
            unmeasured = AnchorReading.NO_EARLIER_FRAME
        )
        val bubble = AnchorReading.note(
            AnchorReading.UNMEASURED, 0.45f, weakProof = false, presses = 1,
            unmeasured = AnchorReading.NOTHING_OF_HIS
        )
        assertNotEquals("one sentence for both sends him to re-teach a fine picture", first, bubble)
        assertTrue(bubble, bubble.contains("البوت كان مغطي الزرار"))
        // Neither of them makes the step fragile: fragile is a claim that the control moves.
        assertFalse(AnchorReading.fragile(AnchorReading.UNMEASURED, 0.45f))
    }

    @Test
    fun anUnmeasuredShareWithNoReasonStillSaysTheFirstPress() {
        // A step taught before the reason was carried: the sentence it always had, not a blank.
        assertEquals(
            "الجزء الثابت: ماتقاسش — أول ضغطة في التسجيل",
            AnchorReading.note(AnchorReading.UNMEASURED, 0.45f, weakProof = false, presses = 1)
        )
    }

    @Test
    fun theGapIsTheSpanOfThePairTheMaskWasCutFrom() {
        // The nearest frame is 400ms old and the second is 2400ms old: the stillness reading used 400,
        // the mask used both. The step must carry 2400, or both of the page's bars read a mask cut across
        // two and a half seconds as a near pair.
        assertEquals(2400, AnchorReading.maskGapMs(cropTs = 10_000L, oldestAt = 7_600L, nearestGapMs = 400))
        // No second frame: the nearest gap stands.
        assertEquals(400, AnchorReading.maskGapMs(cropTs = 10_000L, oldestAt = 9_600L, nearestGapMs = 400))
        // No mask at all: the nearest gap stands.
        assertEquals(400, AnchorReading.maskGapMs(cropTs = 10_000L, oldestAt = 0L, nearestGapMs = 400))
        // A stamp from after the crop cannot describe a pair, and never lowers the reading.
        assertEquals(400, AnchorReading.maskGapMs(cropTs = 10_000L, oldestAt = 11_000L, nearestGapMs = 400))
        assertEquals(900, AnchorReading.maskGapMs(cropTs = 10_000L, oldestAt = 9_100L, nearestGapMs = 900))
    }

    @Test
    fun theOldestFrameIsTheSmallestStampNotTheLargest() {
        // The list arrives newest first, so a max over it is the nearest frame - the bug that made the
        // whole mask-gap fix a no-op. This is the case the commit described and the number did not do:
        // nearest 400ms old, second 2400ms old, and the step has to carry 2400.
        val cropTs = 10_000L
        val used = listOf(cropTs - 400, cropTs - 2_400)
        val oldest = AnchorReading.oldestStamp(used)
        assertEquals(cropTs - 2_400, oldest)
        assertEquals(2_400, AnchorReading.maskGapMs(cropTs, oldest, nearestGapMs = 400))
        // One frame only: the nearest gap stands, unchanged.
        assertEquals(400, AnchorReading.maskGapMs(cropTs, AnchorReading.oldestStamp(listOf(cropTs - 400)), 400))
    }
}
