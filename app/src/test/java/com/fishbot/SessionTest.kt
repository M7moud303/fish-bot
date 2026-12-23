package com.fishbot

import com.fishbot.record.CollectionCheck
import com.fishbot.record.EventOverlay
import com.fishbot.record.Session
import com.fishbot.record.Sessions
import com.fishbot.record.Step
import com.fishbot.record.StepKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A session is one entry: planned from the screen at the start, ended when the bot leaves. */
class SessionTest {

    private val steps = EventOverlay.resolve(
        listOf(
            Step(StepKind.RESOLVE, "شوف المجره", "collection"),
            Step(StepKind.TAKE_MISSING, "خد الناقص"),
            Step(StepKind.TAP, "اختار الحدث"),
            Step(StepKind.WAIT, "استنى")
        )
    )

    @Test
    fun aFixedEventIsPlannedExactlyAsTaught() {
        val plan = Sessions.plan(steps)
        assertEquals(steps, plan.steps)
        assertTrue(plan.missing.isEmpty())
    }

    @Test
    fun theMissingItemsLeadThePlan() {
        val plan = Sessions.plan(steps, CollectionCheck(listOf("سمك 4 نجوم", "سمك 5 نجوم")))
        assertEquals(StepKind.TAKE_MISSING, plan.steps.first().step.kind)
        assertEquals(2, plan.missing.size)
    }

    @Test
    fun aSecondEntryWithAChangedCollectionIsPlannedDifferently() {
        val first = Sessions.plan(steps, CollectionCheck(listOf("سمك 4 نجوم")))
        val second = Sessions.plan(steps, CollectionCheck(listOf("سمك 5 نجوم", "محار")))
        assertNotEquals(first.missing, second.missing)
    }

    @Test
    fun aSessionRecordsOnlyItsOwnResultAndNoStateToResume() {
        val session = Session("الصيد بالرمح تحت الماء", "acc2", startedAt = 1000)
        val plan = Sessions.plan(steps, CollectionCheck(listOf("سمك 4 نجوم")))
        val result = Sessions.result(session, endedAt = 5000, ok = true, reason = "", plan = plan)
        assertEquals("الصيد بالرمح تحت الماء", result.eventKey)
        assertEquals("acc2", result.accountKey)
        assertEquals(1, result.missingCount)
        assertTrue(result.ok)
    }

    @Test
    fun theAccountCarriesNoPlayingLogic() {
        // The same event planned on two accounts is the same plan: the account is only where.
        val a = Sessions.plan(steps, CollectionCheck(listOf("سمك 4 نجوم")))
        val b = Sessions.plan(steps, CollectionCheck(listOf("سمك 4 نجوم")))
        assertEquals(a.steps.map { it.step }, b.steps.map { it.step })
    }
}
