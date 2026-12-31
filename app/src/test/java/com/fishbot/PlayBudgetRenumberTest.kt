package com.fishbot

import com.fishbot.record.PlayBudget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Removing an account moves the played-time keys down a slot, or the survivor reads the removed account's minutes.
 *
 * The keys carry the slot number (`2026-12-30.acc2.ms`), and nothing renumbered them when a slot went away, so
 * after removing `acc1` the survivor's minutes sat under a key nothing reads while the row on home and the line
 * in the report showed `acc1`'s numbers for the same day.
 */
class PlayBudgetRenumberTest {

    private fun keys(vararg k: String) = k.toList()

    @Test
    fun theSurvivorKeepsItsOwnMinutesAndNotTheRemovedOnes() {
        val plan = PlayBudget.renumberKeys(
            keys(
                "2026-12-30.acc1.ms", "2026-12-30.acc1.events",
                "2026-12-30.acc2.ms", "2026-12-30.acc2.events"
            ),
            removed = 1,
            total = 2
        )
        // The removed slot's own numbers go.
        assertEquals(setOf("2026-12-30.acc1.ms", "2026-12-30.acc1.events"), plan.dropped)
        // And the survivor's land in its new slot: its minutes, not the ones that were there.
        assertEquals("2026-12-30.acc1.ms", plan.moves["2026-12-30.acc2.ms"])
        assertEquals("2026-12-30.acc1.events", plan.moves["2026-12-30.acc2.events"])
        assertEquals(2, plan.moves.size)
    }

    @Test
    fun everySlotAboveTheRemovedOneMovesAndNothingBelowIt() {
        val plan = PlayBudget.renumberKeys(
            keys("2026-12-30.acc1.ms", "2026-12-30.acc2.ms", "2026-12-30.acc3.ms", "2026-12-30.acc4.ms"),
            removed = 2,
            total = 4
        )
        assertEquals(setOf("2026-12-30.acc2.ms"), plan.dropped)
        assertEquals("2026-12-30.acc2.ms", plan.moves["2026-12-30.acc3.ms"])
        assertEquals("2026-12-30.acc3.ms", plan.moves["2026-12-30.acc4.ms"])
        // acc1's key is neither moved nor dropped: its number did not change.
        assertTrue("2026-12-30.acc1.ms" !in plan.moves)
        assertTrue("2026-12-30.acc1.ms" !in plan.dropped)
    }

    @Test
    fun aKeyThisReaderDoesNotUnderstandIsLeftAlone() {
        val plan = PlayBudget.renumberKeys(
            keys("someOtherKey", "2026-12-30.ms", "2026-12-30.accX.ms", "2026-12-30.acc2.ms.extra"),
            removed = 1,
            total = 2
        )
        assertTrue(plan.moves.isEmpty())
        assertTrue(plan.dropped.isEmpty())
    }

    @Test
    fun aSlotAboveTheJournalCountIsNotThisRemovalsToMove() {
        // A key left behind by a bigger account count: moving it would invent a slot the journal never wrote.
        val plan = PlayBudget.renumberKeys(keys("2026-12-30.acc5.ms"), removed = 1, total = 2)
        assertTrue(plan.moves.isEmpty())
        assertTrue(plan.dropped.isEmpty())
    }
}
