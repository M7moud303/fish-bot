package com.fishbot

import com.fishbot.capture.treeVerdictLine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A tree with nothing in it is a fact about the game, not a walk that failed.
 *
 * The game draws everything into one GL surface, so the expected answer is 0 and 0 - and that line is
 * the record that its text cannot be read from the accessibility tree, instead of an assumption the
 * next round has to re-litigate.
 */
class TreeVerdictTest {

    @Test
    fun aGameThatOffersNothingReadsAsAFactAndNotAsAFailure() {
        val line = treeVerdictLine("com.igg.castleclash", 0, 0)
        assertTrue("the package is named", line.contains("com.igg.castleclash"))
        assertTrue("it says what was empty", line.contains("0 نص") && line.contains("0 دوس"))
        assertTrue("and it says the pictures are the way in", line.contains("الصور"))
        assertFalse("nothing in it reads as an error", line.contains("فشل"))
    }

    @Test
    fun aTreeWithSomeTextReportsBothNumbers() {
        val line = treeVerdictLine("com.example.game", 12, 3)
        assertTrue(line.contains("12 نص"))
        assertTrue(line.contains("3 دوس"))
    }

    @Test
    fun clickableWithoutTextIsItsOwnAnswer() {
        val line = treeVerdictLine("com.example.game", 0, 5)
        assertTrue("nothing to read", line.contains("0 نص"))
        assertTrue("but things can be pressed", line.contains("5 دوس"))
    }
}
