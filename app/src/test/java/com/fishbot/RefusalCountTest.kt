package com.fishbot

import com.fishbot.safety.TapGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * The guard's stop sentence, with the run's refusal count beside it.
 *
 * The count is on the run's end line now; this is the sentence he actually reads while the run ends. One
 * refusal must read exactly as it always did - a count that always appears would turn a single refusal into
 * a statistic.
 */
class RefusalCountTest {

    private val sentence = "زرار ممنوع — الزرار ده البوت مش بيدوسه"

    @Test
    fun oneRefusalLeavesTheSentenceAlone() {
        assertEquals(sentence, TapGate.refusalLine(sentence, 1))
        assertEquals(sentence, TapGate.refusalLine(sentence, 0))
    }

    @Test
    fun moreThanOneSaysHowMany() {
        val line = TapGate.refusalLine(sentence, 12)
        assertEquals(sentence + " — امتنع 12 مرة", line)
        // The sentence he knows is still there, in front of the count.
        assertFalse(line, line.indexOf(sentence) != 0)
    }
}
