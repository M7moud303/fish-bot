package com.fishbot

import com.fishbot.learn.TeachPause
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The pause a step was taught with, said on the row - and only when it is a pause.
 *
 * Below three seconds the gap between two presses is how fast he plays. A sentence about it would be a
 * line on every row of every teach, and a number he cannot act on.
 */
class TeachPauseTest {

    @Test
    fun aShortGapSaysNothing() {
        assertNull(TeachPause.line(0))
        assertNull(TeachPause.line(1_200))
        assertNull(TeachPause.line(2_999))
    }

    @Test
    fun threeSecondsIsTheFirstOneSaid() {
        assertEquals(
            "بستنى 3 ثانية قبل الخطوة دي — الوقت اللي سيبته وإنت بتعلّم",
            TeachPause.line(3_000)
        )
    }

    @Test
    fun aPartSecondKeepsOneDecimal() {
        assertEquals(
            "بستنى 3.5 ثانية قبل الخطوة دي — الوقت اللي سيبته وإنت بتعلّم",
            TeachPause.line(3_500)
        )
    }

    @Test
    fun theNumberIsTheOneTheRunnerWouldUse() {
        // The loader clamps a taught pause to 60 s; a row that said "بستنى 95 ثانية" would be promising
        // a wait the run never makes.
        assertEquals(
            "بستنى 60 ثانية قبل الخطوة دي — الوقت اللي سيبته وإنت بتعلّم",
            TeachPause.line(95_000)
        )
        assertEquals(
            "بستنى 12 ثانية قبل الخطوة دي — الوقت اللي سيبته وإنت بتعلّم",
            TeachPause.line(12_000)
        )
    }
}
