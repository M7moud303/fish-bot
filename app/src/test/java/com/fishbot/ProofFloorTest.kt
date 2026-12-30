package com.fishbot

import com.fishbot.record.AnchorReading
import com.fishbot.record.MatchThreshold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A teach's proof is measured under the bar it is judged against, so the weak case can happen.
 *
 * The proof search was made at `MatchThreshold.STEP` and the score was then compared against it, which a
 * search made at that floor can never come back under - so `weakProof` was always false, and both
 * sentences written for a picture that cannot find itself were unreachable: the note under the step at
 * teach time, and the row's «الصورة واخدة N% · ضعيفة — بدّلها». The same impossible comparison
 * AccountResolver had, in the teach path.
 */
class ProofFloorTest {

    @Test
    fun theProofIsMeasuredUnderTheBarItIsJudgedAgainst() {
        assertTrue(
            "a search made at the step's own bar can only report scores at or above it, so the weak " +
                "proof could never be reached",
            MatchThreshold.PROOF_FLOOR < MatchThreshold.STEP
        )
    }

    @Test
    fun aWeakProofSaysWhichStepToTeachAgain() {
        assertEquals(
            "the sentence that was unreachable",
            "الصورة دي مش لاقية نفسها على الشاشة اللي اتعلّمت منها — علّم الخطوة تاني",
            AnchorReading.note(share = 0.5f, min = 0.9f, weakProof = true, presses = 1)
        )
    }
}
