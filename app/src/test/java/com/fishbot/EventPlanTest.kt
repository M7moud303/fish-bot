package com.fishbot

import com.fishbot.record.EventPlan
import com.fishbot.record.Step
import com.fishbot.record.StepKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A resolved step is a property of the step, not of the event's name. These tests are about that:
 * an event carries one only if he taught one, nothing inherits it by name, and the resolver is
 * always named.
 */
class EventPlanTest {

    private val fixed = listOf(
        Step(StepKind.TAP, "افتح الاحداث"),
        Step(StepKind.TAP, "اختار الحدث"),
        Step(StepKind.WAIT, "استنى")
    )

    private val withCollection = listOf(
        Step(StepKind.RESOLVE, "شوف المجموعه وخد الناقص", "collection"),
        Step(StepKind.TAP, "اختار الحدث"),
        Step(StepKind.WAIT, "استنى")
    )

    @Test
    fun anEventWithoutAResolvedStepHasNone() {
        assertEquals(emptyList<String>(), EventPlan.resolversIn(fixed))
        assertFalse(fixed.any { EventPlan.isResolved(it) })
    }

    @Test
    fun aResolvedStepNamesItsResolver() {
        assertEquals(listOf("collection"), EventPlan.resolversIn(withCollection))
        assertTrue(EventPlan.isResolved(withCollection.first()))
    }

    @Test
    fun theResolverIsThePropertyNotTheEventName() {
        // The same resolver on two different events, and none on a third: nothing is hardcoded.
        val plans = mapOf(
            "الصيد بالرمح تحت الماء" to withCollection,
            "الصيد بالرمح في البحر المفتوح" to withCollection,
            "الصيد العادي" to fixed
        )
        assertEquals(
            listOf("الصيد بالرمح تحت الماء", "الصيد بالرمح في البحر المفتوح"),
            EventPlan.eventsWithResolvedSteps(plans)
        )
    }

    @Test
    fun aResolvedStepCannotBeAnonymous() {
        assertThrows(IllegalArgumentException::class.java) {
            Step(StepKind.RESOLVE, "من غير resolver")
        }
    }

    @Test
    fun aFixedStepCannotPretendToBeResolved() {
        assertThrows(IllegalArgumentException::class.java) {
            Step(StepKind.TAP, "دوس", "collection")
        }
    }
}
