package com.fishbot

import com.fishbot.record.EventOverlay
import com.fishbot.record.Step
import com.fishbot.record.StepKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shared steps referenced, event touches layered on top, and an override that is visible. */
class EventOverlayTest {

    private val shared = listOf(
        Step(StepKind.TAP, "افتح الاحداث", id = "open-events"),
        Step(StepKind.TAP, "اختار الحدث", id = "pick-event"),
        Step(StepKind.WAIT, "استنى", id = "wait")
    )

    @Test
    fun anEventWithNoTouchesRunsTheLibraryExactly() {
        val resolved = EventOverlay.resolve(shared)
        assertEquals(shared, resolved.map { it.step })
        assertTrue(resolved.none { it.overridden })
    }

    @Test
    fun anEventCanAddItsOwnTouchAfterTheLibrary() {
        val mine = Step(StepKind.TAP, "دوس على المجره", id = "my-collection")
        val resolved = EventOverlay.resolve(shared, own = listOf(mine))
        assertEquals(4, resolved.size)
        assertEquals(mine, resolved.last().step)
        assertTrue(resolved.last().overridden)
    }

    @Test
    fun anOverrideReplacesTheSharedStepInPlaceAndSaysSo() {
        val replacement = Step(StepKind.TAP, "اختار حدث تاني", id = "pick-event")
        val resolved = EventOverlay.resolve(shared, overrides = mapOf("pick-event" to replacement))
        assertEquals(replacement, resolved[1].step)
        assertTrue("the override has to be visible", resolved[1].overridden)
        assertEquals(listOf("pick-event"), EventOverlay.overriddenIds(shared, mapOf("pick-event" to replacement)))
    }

    @Test
    fun editingTheLibraryStillReachesEveryEvent() {
        val edited = listOf(shared[0].copy(label = "افتح الأحداث"), shared[1], shared[2])
        val resolved = EventOverlay.resolve(edited)
        assertEquals("افتح الأحداث", resolved[0].step.label)
        assertFalse(resolved[0].overridden)
    }
}
