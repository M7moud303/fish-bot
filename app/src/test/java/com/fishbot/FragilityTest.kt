package com.fishbot

import com.fishbot.record.Fragility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When a step is called fragile, and when it stops being.
 *
 * Against the bar it plays at, not against the first score it ever got - and a step that comes back over the
 * bar loses the flag instead of wearing it for the rest of its life.
 */
class FragilityTest {

    private val bar = 0.86

    @Test
    fun aStepAtTheBarIsNotFragile() {
        // 0.94 then 0.88: a drop of 0.06, and still above the bar.
        val first = Fragility.after(seen = -1.0, fragile = false, anchor = "", score = 0.94, threshold = bar)
        assertEquals(0.94, first!!.seen, 0.0)
        assertFalse(first.fragile)
        val second = Fragility.after(seen = 0.94, fragile = false, anchor = "", score = 0.88, threshold = bar)
        // Nothing worth writing: the best score is still 0.94 and the flag is still off.
        assertNull(second)
    }

    @Test
    fun aStepUnderTheBarIsFragile() {
        val after = Fragility.after(seen = 0.94, fragile = false, anchor = "", score = 0.84, threshold = bar)
        assertNotNull(after)
        assertTrue(after!!.fragile)
        assertTrue("the sentence says the bar it missed", after.anchor.contains("تحت الحد 86%"))
        assertEquals("the best score is kept, not the low one", 0.94, after.seen, 0.0)
    }

    @Test
    fun aStepBackOverTheBarLosesTheFlag() {
        val after = Fragility.after(
            seen = 0.94, fragile = true, anchor = "قديم", score = 0.93, threshold = bar
        )
        assertNotNull(after)
        assertFalse(after!!.fragile)
        assertEquals("", after.anchor)
        assertEquals("and the best score moves up", 0.94, after.seen, 0.0)
    }

    @Test
    fun aFlagAlreadyThereIsNotWrittenTwice() {
        assertNull(Fragility.after(seen = 0.94, fragile = true, anchor = "قديم", score = 0.80, threshold = bar))
    }

    @Test
    fun theBestScoreIsTheBestNotTheFirst() {
        val after = Fragility.after(seen = 0.90, fragile = false, anchor = "", score = 0.95, threshold = bar)
        assertEquals(0.95, after!!.seen, 0.0)
    }
}
