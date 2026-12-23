package com.fishbot

import com.fishbot.record.Dependencies
import com.fishbot.record.Step
import com.fishbot.record.StepKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Prerequisites: B before A, cycles refused, and a missing prerequisite named instead of skipped. */
class DependenciesTest {

    private val available = setOf("A", "B", "C")

    @Test
    fun thePrerequisiteRunsFirstThenTheEvent() {
        val result = Dependencies.resolve("A", mapOf("A" to listOf("B")), available)
        assertTrue(result is Dependencies.Resolution.Order)
        assertEquals(listOf("B", "A"), (result as Dependencies.Resolution.Order).keys)
    }

    @Test
    fun aChainIsWalkedDepthFirst() {
        val result = Dependencies.resolve(
            "A", mapOf("A" to listOf("B"), "B" to listOf("C")), available
        )
        assertEquals(listOf("C", "B", "A"), (result as Dependencies.Resolution.Order).keys)
    }

    @Test
    fun aCycleIsRefusedAndReported() {
        val result = Dependencies.resolve("A", mapOf("A" to listOf("B"), "B" to listOf("A")), available)
        assertTrue(result is Dependencies.Resolution.Cycle)
    }

    @Test
    fun aMissingPrerequisiteIsNamed() {
        val result = Dependencies.resolve("A", mapOf("A" to listOf("Z")), available)
        assertTrue(result is Dependencies.Resolution.Missing)
        assertEquals("A", (result as Dependencies.Resolution.Missing).event)
        assertEquals("Z", result.needs)
        assertTrue(Dependencies.endLine(result, "A").contains("Z"))
    }

    @Test
    fun aTooDeepChainIsRefusedRatherThanRun() {
        val deep = mapOf("A" to listOf("B"), "B" to listOf("C"), "C" to listOf("A"))
        assertTrue(Dependencies.resolve("A", deep, available) is Dependencies.Resolution.Cycle)
    }

    @Test
    fun aPrerequisiteIsAStepInTheEventNotAFlag() {
        val steps = listOf(
            Step(StepKind.REQUIRES, "لازم حدث تاني", "الصيد بالرمح تحت الماء"),
            Step(StepKind.TAP, "دوس")
        )
        assertEquals(listOf("الصيد بالرمح تحت الماء"), Dependencies.prerequisitesOf(steps))
    }
}
