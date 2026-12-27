package com.fishbot

import com.fishbot.capture.farmRuleFor
import com.fishbot.record.RunsRule
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * A rule repeats what he set it on, and nothing is inherited by being listed.
 *
 * A row that happens to sit under a farming mode must not start farming because of where it is listed - that would
 * repeat something he asked for once, on his account, with his entries. It was the other way round for a while: the
 * guard refused every row outright, so an event he taught from the game's own window could never repeat at all, and
 * the repeat he asked for was stranded on the older of the two event systems.
 */
class FarmRuleTest {

    private val rule = RunsRule(ceiling = 5, budgetMs = 30 * 60_000L, settleMs = 8_000L)

    @Test
    fun aRowWithItsOwnRuleFarms() {
        assertSame("the rule he set on that row", rule, farmRuleFor(isRow = true, rule = rule))
    }

    @Test
    fun aRowWithoutARuleRunsOnce() {
        // Nothing is inherited by listing: a row under a farming mode has no rule of its own, so it runs once.
        assertNull(farmRuleFor(isRow = true, rule = null))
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
