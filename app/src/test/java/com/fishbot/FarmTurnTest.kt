package com.fishbot

import com.fishbot.record.FarmTurn
import com.fishbot.record.ModeFarm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A mode that holds more than one farm, and the two ceilings it has to keep apart.
 *
 * Each farm has its own limit for the day and the mode has one across all of them. Counting either as the other is
 * the shape that has bitten this app before: a mode that played its full thirty on the first farm and stopped, or one
 * that played ninety because thirty was read per farm and thirty was read again as the mode's.
 *
 * And the turn itself: the first farm with rounds left held the turn until it was spent, so with both ceilings
 * defaulting to thirty a mode of three farms played farm one thirty times and left the others on zero. The turn goes
 * to the farm with the fewest rounds, which is the only rule that makes a turn out of a list.
 */
class FarmTurnTest {

    private val farms = listOf(
        ModeFarm("row-a", ceiling = 2),
        ModeFarm("row-b", ceiling = 3)
    )

    private fun done(vararg pairs: Pair<String, Int>): (String) -> Int {
        val map = pairs.toMap()
        return { map[it] ?: 0 }
    }

    /** The farms in the order the turn takes them, until none is in turn. */
    private fun order(farms: List<ModeFarm>, missing: (String) -> Boolean = { false }): List<String> {
        val counts = HashMap<String, Int>()
        val out = ArrayList<String>()
        while (true) {
            val next = FarmTurn.inTurn(farms, { counts[it] ?: 0 }, missing) ?: break
            out.add(next.rowId)
            counts[next.rowId] = (counts[next.rowId] ?: 0) + 1
            if (out.size > 200) break
        }
        return out
    }

    @Test
    fun theTurnGoesToTheFarmWithTheFewestRounds() {
        assertEquals("row-a", FarmTurn.inTurn(farms, done())?.rowId)
        assertEquals("row-b", FarmTurn.inTurn(farms, done("row-a" to 1))?.rowId)
        // A tie goes to his order, and the spent farm drops out by itself.
        assertEquals("row-a", FarmTurn.inTurn(farms, done("row-a" to 1, "row-b" to 1))?.rowId)
        assertEquals("row-b", FarmTurn.inTurn(farms, done("row-a" to 2, "row-b" to 1))?.rowId)
        assertNull(FarmTurn.inTurn(farms, done("row-a" to 2, "row-b" to 3)))
    }

    @Test
    fun twoFarmsOfTwoAndThreeTakeTurns() {
        assertEquals(listOf("row-a", "row-b", "row-a", "row-b", "row-b"), order(farms))
    }

    @Test
    fun threeFarmsOfThirtyShareAModeCeilingOfThirty() {
        val three = listOf(
            ModeFarm("row-a", ceiling = 30),
            ModeFarm("row-b", ceiling = 30),
            ModeFarm("row-c", ceiling = 30)
        )
        val counts = HashMap<String, Int>()
        var total = 0
        while (!FarmTurn.modeClosed(total, 30)) {
            val next = FarmTurn.inTurn(three, { counts[it] ?: 0 }) ?: break
            counts[next.rowId] = (counts[next.rowId] ?: 0) + 1
            total = FarmTurn.total(three, { counts[it] ?: 0 })
        }
        // Ten each, and the mode closes on its own total rather than on the first farm's ceiling.
        assertEquals(mapOf("row-a" to 10, "row-b" to 10, "row-c" to 10), counts.toMap())
        assertEquals(30, total)
        assertTrue(FarmTurn.modeClosed(total, 30))
    }

    @Test
    fun everyFarmSpentMeansNothingIsInTurn() {
        assertNull(FarmTurn.inTurn(farms, done("row-a" to 2, "row-b" to 3)))
        assertTrue(FarmTurn.allDone(farms, done("row-a" to 2, "row-b" to 3)))
        assertFalse(FarmTurn.allDone(farms, done("row-a" to 2, "row-b" to 1)))
    }

    @Test
    fun aFarmNamingADeletedRowIsSkippedNotPlayed() {
        val missing = { id: String -> id == "row-a" }
        assertEquals("row-b", FarmTurn.inTurn(farms, done(), missing)?.rowId)
        assertEquals(listOf("row-b", "row-b", "row-b"), order(farms, missing))
        // And a mode whose only farm is gone has nothing in turn, without being called finished.
        val onlyMissing = listOf(ModeFarm("row-a", ceiling = 2))
        assertNull(FarmTurn.inTurn(onlyMissing, done(), missing))
    }

    @Test
    fun theModesTotalIsEveryRoundAcrossEveryFarm() {
        assertEquals(0, FarmTurn.total(farms, done()))
        assertEquals(3, FarmTurn.total(farms, done("row-a" to 1, "row-b" to 2)))
        // A count above a farm's own ceiling is still counted: the number on the line is what happened.
        assertEquals(9, FarmTurn.total(farms, done("row-a" to 4, "row-b" to 5)))
    }

    @Test
    fun theModesCeilingClosesAcrossTheFarms() {
        val total = FarmTurn.total(farms, done("row-a" to 2, "row-b" to 3))
        assertTrue(FarmTurn.modeClosed(total, 5))
        assertFalse(FarmTurn.modeClosed(total, 6))
        // A mode with no ceiling set is not closed by arithmetic: the farm ceilings still bound it.
        assertFalse(FarmTurn.modeClosed(total, 0))
    }
}
