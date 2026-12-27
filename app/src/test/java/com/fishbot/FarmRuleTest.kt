package com.fishbot

import com.fishbot.capture.farmRuleFor
import com.fishbot.record.RunsRule
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * A row he picked by hand is one run, however it is listed.
 *
 * The runs rule lives on the mode. A row that happens to sit under a farming mode must not start
 * farming because of where it is listed - that would repeat something he asked for once, on his
 * account, with his entries.
 */
class FarmRuleTest {

    private val rule = RunsRule(ceiling = 5, budgetMs = 30 * 60_000L, settleMs = 8_000L)

    @Test
    fun aHandPickedRowNeverFarms() {
        assertNull("a row he picked is one run", farmRuleFor(isRow = true, rule = rule))
    }

    @Test
    fun aModeFarmsUnderItsOwnRule() {
        assertSame(rule, farmRuleFor(isRow = false, rule = rule))
    }

    @Test
    fun aModeWithoutARuleRunsOnce() {
        assertNull(farmRuleFor(isRow = false, rule = null))
    }
}
