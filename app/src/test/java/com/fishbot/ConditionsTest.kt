package com.fishbot

import com.fishbot.record.Condition
import com.fishbot.record.Conditions
import com.fishbot.record.Step
import com.fishbot.record.StepKind
import com.fishbot.record.Watch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Conditions are read from the screen's text, and a condition with nothing to watch is refused. */
class ConditionsTest {

    private val tap = Step(StepKind.TAP, "دوس")

    private val screen = listOf("الاحداث", "حدث 1", "3 خطوات", "الصيد بالرمح تحت الماء")

    @Test
    fun aLabelAppearingIsSeen() {
        val c = Condition(Watch.LabelAppears("الصيد بالرمح"), tap, "لما الصيد يبان")
        assertTrue(Conditions.holds(c, screen))
        assertFalse(Conditions.holds(c, listOf("الاحداث", "حدث 1")))
    }

    @Test
    fun aCountCrossingTheThresholdIsSeen() {
        val c = Condition(Watch.CountAtLeast("خطوات", 3), tap, "لما الخطوات توصل 3")
        assertTrue(Conditions.holds(c, screen))
        assertFalse(Conditions.holds(c, listOf("حدث 1", "2 خطوات")))
    }

    @Test
    fun aScreenChangeIsSeenByItsKey() {
        val c = Condition(Watch.ScreenChanged("الصيد بالرمح تحت الماء"), tap, "لما الشاشه تتغير")
        assertTrue(Conditions.holds(c, screen))
    }

    @Test
    fun aConditionWithNothingToWatchIsRefused() {
        val empty = Condition(Watch.LabelAppears("   "), tap, "من غير حاجه")
        assertFalse(Conditions.valid(empty))
        assertFalse(Conditions.holds(empty, screen))
        var threw = false
        try { Conditions.require(empty) } catch (e: IllegalArgumentException) { threw = true }
        assertTrue("a condition that watches nothing must be refused", threw)
    }

    @Test
    fun theFirstConditionThatHoldsWins() {
        val a = Condition(Watch.LabelAppears("مش موجود"), tap, "أ")
        val b = Condition(Watch.LabelAppears("الاحداث"), tap, "ب")
        val c = Condition(Watch.LabelAppears("حدث"), tap, "ج")
        assertEquals("ب", Conditions.firstTrue(listOf(a, b, c), screen)?.name)
        assertNull(Conditions.firstTrue(listOf(a), screen))
    }
}
