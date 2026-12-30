package com.fishbot

import com.fishbot.record.StepEffect
import com.fishbot.record.settledEffectWord
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The word a press is written with once the phone says it cancelled the gesture.
 *
 * The defect this pins: a cancelled press was settled as «unchanged» or «saw-same», and three of those
 * in a row are the sentence that tells him his row's presses have stopped changing anything - about
 * presses the run never made. Cancelled wins over everything, and it is «unchecked», the one word the
 * reading counts neither way.
 */
class CancelledEffectWordTest {

    @Test
    fun aCancelledPressIsUncheckedWhateverWasMeasured() {
        assertEquals(StepEffect.NONE_WORD, settledEffectWord(declared = true, changed = true, cancelled = true))
        assertEquals(StepEffect.NONE_WORD, settledEffectWord(declared = true, changed = false, cancelled = true))
        assertEquals(StepEffect.NONE_WORD, settledEffectWord(declared = false, changed = true, cancelled = true))
        assertEquals(StepEffect.NONE_WORD, settledEffectWord(declared = false, changed = false, cancelled = true))
    }

    @Test
    fun aPressThatLeftKeepsTheWordsItAlwaysHad() {
        assertEquals(StepEffect.CHANGED_WORD, settledEffectWord(declared = true, changed = true, cancelled = false))
        assertEquals(StepEffect.UNCHANGED_WORD, settledEffectWord(declared = true, changed = false, cancelled = false))
        assertEquals(StepEffect.SAW_CHANGE_WORD, settledEffectWord(declared = false, changed = true, cancelled = false))
        assertEquals(StepEffect.SAW_SAME_WORD, settledEffectWord(declared = false, changed = false, cancelled = false))
    }
}
