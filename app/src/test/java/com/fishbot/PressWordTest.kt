package com.fishbot

import com.fishbot.record.StepEffect
import com.fishbot.record.effectWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The word a watched press is written with, and the half of the deadline it was silently missing.
 *
 * No taught row declares an effect - a teach records a picture and a tap - so every press he made on a row
 * he taught was written `unchecked`, and nothing ever settled. The runner watches every press now; these
 * tests pin that a taught press is never written unchecked, and that the ledger still tells a press that
 * promised something from one that only observed.
 */
class PressWordTest {

    @Test
    fun aTaughtPressThatMovedTheScreenIsWrittenAsSeen() {
        assertEquals(StepEffect.SAW_CHANGE_WORD, effectWord(declared = false, changed = true))
    }

    @Test
    fun aTaughtPressThatDidNothingIsWrittenAsSeenAndNotAsAPromiseBroken() {
        assertEquals(StepEffect.SAW_SAME_WORD, effectWord(declared = false, changed = false))
        assertNotEquals(StepEffect.UNCHANGED_WORD, effectWord(declared = false, changed = false))
    }

    @Test
    fun aTaughtPressIsNeverUnchecked() {
        for (changed in listOf(false, true)) {
            val word = effectWord(declared = false, changed = changed)
            assertNotEquals("changed=$changed", StepEffect.NONE_WORD, word)
        }
    }

    @Test
    fun aDeclaredPressKeepsTheTwoWordsItAlwaysHad() {
        assertEquals(StepEffect.CHANGED_WORD, effectWord(declared = true, changed = true))
        assertEquals(StepEffect.UNCHANGED_WORD, effectWord(declared = true, changed = false))
    }

    @Test
    fun theFourWordsAreDistinct() {
        val words = listOf(
            effectWord(true, true), effectWord(true, false),
            effectWord(false, true), effectWord(false, false)
        )
        assertEquals(words.size, words.toSet().size)
    }
}
